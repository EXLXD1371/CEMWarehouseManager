import { test, expect, type Page } from '@playwright/test'
import type { Loan, Employee } from '../src/types'

const employee: Employee = { id: 'LinXiudeng', name: '传媒管理员', phone: null, role: 'SUPER_ADMIN', canOperate: true, enabled: true, avatar: null }
const seed: Loan = {
  id: 1, borrower: { name: '测试借用人', studentId: '20260001', phone: '13800000000', department: '化工学院传媒中心' },
  borrowedAt: '2026-12-06T10:00:00', expectedOn: '2026-12-06', createdAt: '2026-12-06T10:00:01', createdBy: '传媒管理员（LinXiudeng）',
  pending: 0, outstanding: 2, returned: 0,
  items: [
    { id: 11, equipmentId: '01010101', equipmentName: 'Canon EOS 5D Mark III', quantity: 1, status: 'OVERDUE', checkedOutAt: '2026-12-06T10:00:01', checkedOutBy: '传媒管理员（LinXiudeng）', returnedAt: null, returnedBy: null },
    { id: 12, equipmentId: '01040101', equipmentName: '蔡司 16–35mm 镜头', quantity: 1, status: 'OVERDUE', checkedOutAt: '2026-12-06T10:00:01', checkedOutBy: '传媒管理员（LinXiudeng）', returnedAt: null, returnedBy: null },
  ],
}

async function mockApi(page: Page, user = employee) {
  const loan = structuredClone(seed)
  const equipment = loan.items.map(i => ({ id: i.equipmentId, name: i.equipmentName, categoryId: i.equipmentId.slice(0, 4), purchasedOn: null, remark: null, quantity: 1, archived: false, available: false, lastLoanId: 1, state: 'BORROWED', activeLoan: true }))
  const returnedIds: number[][] = []
  await page.route('**/api/**', async route => {
    const url = new URL(route.request().url())
    const path = url.pathname
    const json = (body: unknown) => route.fulfill({ json: body })
    if (path === '/api/auth/csrf') return json({ token: 'test-csrf', headerName: 'X-CSRF-TOKEN' })
    if (path === '/api/auth/login') return route.fulfill({ status: 204 })
    if (path === '/api/auth/me') return json(user)
    if (path === '/api/dashboard') return json({ assets: 273, available: 239, outstanding: 34, overdue: 2 })
    if (path === '/api/loans') return json({ items: [loan], total: 1, page: 1, size: 20 })
    if (path === '/api/loans/1') return json(loan)
    if (path === '/api/loans/1/return') {
      const ids = route.request().postDataJSON().itemIds as number[]
      returnedIds.push(ids)
      for (const item of loan.items) if (ids.includes(item.id)) { item.returnedAt = '2026-12-07T12:30:00'; item.returnedBy = '传媒管理员（LinXiudeng）'; item.status = 'RETURNED_LATE' }
      loan.returned = loan.items.filter(i => i.returnedAt).length
      loan.outstanding = 2 - loan.returned
      return json(loan)
    }
    if (path === '/api/equipment') {
      const selected = equipment.filter(item => item.categoryId.startsWith(url.searchParams.get('category') || ''))
      return json({ items: selected, page: 1, size: 20, total: selected.length })
    }
    if (path === '/api/history') {
      const events = loan.items.flatMap(item => {
        const common = { orderId: loan.id, itemId: item.id, equipmentId: item.equipmentId, equipmentName: item.equipmentName, quantity: 1,
          borrower: loan.borrower, borrowedAt: loan.borrowedAt, expectedOn: loan.expectedOn,
          checkedOutAt: item.checkedOutAt, checkedOutBy: item.checkedOutBy, returnedAt: item.returnedAt, returnedBy: item.returnedBy, status: item.status }
        const result = [{ ...common, id: `${item.id}-CHECKOUT`, operation: 'CHECKOUT', operatedAt: item.checkedOutAt!, operator: item.checkedOutBy }]
        if (item.returnedAt) result.push({ ...common, id: `${item.id}-RETURN`, operation: 'RETURN', operatedAt: item.returnedAt, operator: item.returnedBy })
        return result
      }).filter(item => (!url.searchParams.get('operation') || item.operation === url.searchParams.get('operation'))
        && (!url.searchParams.get('state') || item.status === url.searchParams.get('state'))
        && (!url.searchParams.get('from') || item.operatedAt.slice(0, 10) >= url.searchParams.get('from')!)
        && (!url.searchParams.get('to') || item.operatedAt.slice(0, 10) <= url.searchParams.get('to')!)
        && JSON.stringify(item).includes(url.searchParams.get('query') || ''))
        .sort((a, b) => b.operatedAt.localeCompare(a.operatedAt))
      return json({ items: events, page: 1, size: 20, total: events.length })
    }
    if (path === '/api/catalog') return json({ warehouses: [{ id: '01', name: '影像设备' }, { id: '02', name: '灯光设备' }], categories: [{ id: '0101', warehouseId: '01', name: '单反相机', hint: '顺序编号' }, { id: '0104', warehouseId: '01', name: '镜头', hint: '01E卡口；02EF卡口' }, { id: '0201', warehouseId: '02', name: '影视灯光', hint: '顺序编号' }] })
    return route.fulfill({ status: 404, json: { message: `Unhandled mock: ${path}` } })
  })
  return returnedIds
}

test('login, dashboard and leading-zero equipment display', async ({ page }, testInfo) => {
  await mockApi(page)
  await page.goto('/login')
  await expect(page.getByRole('heading', { name: '登录工作空间' })).toBeVisible()
  await page.screenshot({ path: `../docs/screenshots/login-${testInfo.project.name}.png`, fullPage: true })
  await page.getByPlaceholder('请输入学号或联系电话').fill('LinXiudeng')
  await page.getByPlaceholder('请输入密码').fill('test-only-password')
  await page.getByRole('button', { name: '登录', exact: true }).click()
  await expect(page.getByRole('heading', { name: '你好，传媒管理员' })).toBeVisible()
  await page.screenshot({ path: `../docs/screenshots/dashboard-${testInfo.project.name}.png`, fullPage: true })
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBeTruthy()
  await page.getByRole('link', { name: '设备资产', exact: true }).click()
  await expect(page.getByText('01010101', { exact: true }).filter({ visible: true })).toBeVisible()
  await expect(page.locator('.el-loading-mask:visible')).toHaveCount(0)
  await page.screenshot({ path: `../docs/screenshots/equipment-${testInfo.project.name}.png`, fullPage: true, animations: 'disabled' })
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBeTruthy()
})

test('returns only checked equipment and keeps other line overdue', async ({ page }, testInfo) => {
  const submissions = await mockApi(page)
  await page.goto('/loans/1')
  await expect(page.getByRole('heading', { name: '借用单 #1' })).toBeVisible()
  if (testInfo.project.name === 'mobile') {
    await page.getByTestId('loan-card-01010101').locator('label.el-checkbox').click()
  } else {
    await page.getByRole('row').filter({ hasText: '01010101' }).locator('label.el-checkbox').click()
  }
  await page.getByRole('button', { name: '归还所选（1）' }).click()
  await page.getByRole('button', { name: '确认', exact: true }).click()
  await expect(page.getByText('1 件已归还 · 1 件未归还 · 0 件待借出')).toBeVisible()
  if (testInfo.project.name === 'mobile') {
    await expect(page.getByTestId('loan-card-01040101')).toContainText('超时未归还')
  } else {
    await expect(page.getByRole('row').filter({ hasText: '01040101' })).toContainText('超时未归还')
  }
  expect(submissions).toEqual([[11]])
  await expect(page.getByRole('dialog', { name: '确认设备交接' })).toBeHidden()
  await page.locator('.el-message').waitFor({ state: 'hidden' })
  await page.screenshot({ path: `../docs/screenshots/partial-return-${testInfo.project.name}.png`, fullPage: true, animations: 'disabled' })
  await page.getByRole('link', { name: '借还流水', exact: true }).click()
  await expect(page.getByText('共 3 条流水')).toBeVisible()
  await expect(page.getByRole('button', { name: '导入迁移 JSON' })).toHaveCount(0)
  await page.screenshot({ path: `../docs/screenshots/movements-${testInfo.project.name}.png`, fullPage: true, animations: 'disabled' })
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBeTruthy()
  await page.locator('.el-select').filter({ has: page.getByRole('combobox', { name: '筛选操作类型' }) }).click()
  await page.getByRole('option', { name: '归还', exact: true }).click()
  await expect(page.getByText('共 1 条流水')).toBeVisible()
  await page.getByRole('button', { name: '详情', exact: true }).filter({ visible: true }).click()
  const dialog = page.getByRole('dialog', { name: '流水详情' })
  await expect(dialog).toContainText('测试借用人（20260001）')
  await expect(dialog).toContainText('2026-12-07 12:30:00')
  await expect(dialog).toContainText('传媒管理员（LinXiudeng）')
  await dialog.getByRole('button', { name: /close|关闭/i }).click()
  await page.getByRole('button', { name: '重置', exact: true }).click()
  await expect(page.getByText('共 3 条流水')).toBeVisible()
  await page.locator('.el-select').filter({ has: page.getByRole('combobox', { name: '筛选当前归还状态' }) }).click()
  await page.getByRole('option', { name: '超时未归还', exact: true }).click()
  await expect(page.getByText('共 1 条流水')).toBeVisible()
  await page.getByPlaceholder('操作开始日期').fill('2026-12-08')
  await page.getByPlaceholder('操作开始日期').press('Enter')
  await expect(page.getByText('共 0 条流水')).toBeVisible()
})

test('warehouse then category filtering supports warehouse-wide and clearing', async ({ page }, testInfo) => {
  await mockApi(page)
  await page.goto('/equipment')
  const picker = page.locator('.el-cascader')
  await picker.click()
  const menu = page.locator('.equipment-category-menu:visible')
  await menu.getByText('影像设备', { exact: true }).click()
  await expect(menu.getByText('单反相机', { exact: true })).toBeVisible()
  await expect(menu.getByText('影视灯光', { exact: true })).toHaveCount(0)
  await menu.getByText('单反相机', { exact: true }).click()
  await expect(page.getByText('共 1 件设备')).toBeVisible()
  await picker.click()
  await expect(menu.getByText('镜头', { exact: true })).toBeVisible()
  const bounds = await menu.boundingBox()
  expect(bounds!.x).toBeGreaterThanOrEqual(0)
  expect(bounds!.x + bounds!.width).toBeLessThanOrEqual(page.viewportSize()!.width)
  await page.screenshot({ path: `../docs/screenshots/equipment-filter-${testInfo.project.name}.png`, fullPage: true, animations: 'disabled' })
  await menu.getByText('全部分类', { exact: true }).click()
  await expect(page.getByText('共 2 件设备')).toBeVisible()
  await picker.click()
  await menu.getByText('灯光设备', { exact: true }).click()
  await expect(menu.getByText('单反相机', { exact: true })).toHaveCount(0)
  await menu.getByText('影视灯光', { exact: true }).click()
  await expect(page.getByText('共 0 件设备')).toBeVisible()
  await picker.hover()
  await picker.locator('.icon-circle-close').click()
  await expect(page.getByText('共 2 件设备')).toBeVisible()
})

test('ordinary employee without operation permission sees no checkout controls', async ({ page }) => {
  await mockApi(page, { ...employee, id: '20260002', role: 'USER', canOperate: false })
  await page.goto('/loans')
  await expect(page.getByText('你的借还操作权限尚未开启，请联系管理员。')).toBeVisible()
  await expect(page.getByRole('button', { name: '＋ 登记借用' })).toHaveCount(0)
  await page.goto('/loans/1')
  await expect(page.getByRole('button', { name: /归还所选/ })).toHaveCount(0)
})
