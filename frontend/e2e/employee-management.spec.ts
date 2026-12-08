import { test, expect, type Page } from '@playwright/test'
import type { Employee } from '../src/types'

async function fixture(page: Page, role: Employee['role'], fail = false) {
  let employees = [
    { id: 'LinXiudeng', name: '超级管理员', role: 'SUPER_ADMIN', enabled: true, canOperate: true },
    { id: '20260001', name: '值班管理员', role: 'ADMIN', enabled: true, canOperate: true },
    { id: '001234', name: '测试员工', role: 'USER', enabled: true, canOperate: true },
  ]
  const deleted: string[] = []
  await page.route('**/api/**', async route => {
    const request = route.request(), path = new URL(request.url()).pathname
    if (path === '/api/auth/me') return route.fulfill({ json: {
      id: role === 'SUPER_ADMIN' ? 'LinXiudeng' : '20260001', name: '当前员工', role, enabled: true, canOperate: true,
    } })
    if (path === '/api/auth/csrf') return route.fulfill({ json: { token: 'csrf', headerName: 'X-CSRF-TOKEN' } })
    if (path === '/api/employees') return route.fulfill({ json: employees.filter(e => role === 'SUPER_ADMIN' || e.role === 'USER') })
    if (path.startsWith('/api/employees/') && request.method() === 'DELETE') {
      deleted.push(path)
      expect(request.headers()['x-csrf-token']).toBe('csrf')
      if (fail) return route.fulfill({ status: 403, json: { message: '无权删除该员工' } })
      employees = employees.filter(e => path !== `/api/employees/${e.id}`)
      return route.fulfill({ status: 204 })
    }
    return route.fulfill({ status: 404 })
  })
  return deleted
}

for (const role of ['ADMIN', 'SUPER_ADMIN'] as const) {
  test(`${role} deletes employees only after confirmation`, async ({ page }, info) => {
    const deleted = await fixture(page, role)
    await page.goto('/employees')
    const row = page.getByRole('row').filter({ hasText: '001234' })
    await expect(row).toBeVisible()
    if (role === 'SUPER_ADMIN') {
      await expect(page.getByRole('row').filter({ hasText: 'LinXiudeng' }).getByRole('button', { name: '删除', exact: true })).toHaveCount(0)
      await expect(page.getByRole('row').filter({ hasText: '20260001' }).getByRole('button', { name: '删除', exact: true })).toBeVisible()
    }
    await row.getByRole('button', { name: '删除', exact: true }).click()
    const confirmation = page.getByRole('dialog', { name: '删除员工' })
    await expect(confirmation).toContainText('历史借还记录继续保留')
    await page.screenshot({ path: `../docs/screenshots/employees-delete-${role.toLowerCase()}-${info.project.name}.png`, fullPage: true, animations: 'disabled' })
    await confirmation.getByRole('button', { name: '取消', exact: true }).click()
    expect(deleted).toHaveLength(0)
    await expect(row).toBeVisible()
    await row.getByRole('button', { name: '删除', exact: true }).click()
    await confirmation.getByRole('button', { name: '删除员工', exact: true }).click()
    await expect(row).toHaveCount(0)
    expect(deleted).toEqual(['/api/employees/001234'])
    if (role === 'SUPER_ADMIN') {
      await page.getByRole('row').filter({ hasText: '20260001' }).getByRole('button', { name: '删除', exact: true }).click()
      await confirmation.getByRole('button', { name: '删除员工', exact: true }).click()
      await expect(page.getByRole('row').filter({ hasText: '20260001' })).toHaveCount(0)
    }
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBeTruthy()
  })
}

test('failed employee deletion keeps the row and reports the error', async ({ page }) => {
  await fixture(page, 'ADMIN', true)
  await page.goto('/employees')
  const row = page.getByRole('row').filter({ hasText: '001234' })
  await row.getByRole('button', { name: '删除', exact: true }).click()
  await page.getByRole('dialog', { name: '删除员工' }).getByRole('button', { name: '删除员工', exact: true }).click()
  await expect(page.getByText('无权删除该员工', { exact: true })).toBeVisible()
  await expect(row).toBeVisible()
  await expect(row.getByRole('button', { name: '删除', exact: true })).toBeEnabled()
})

test('ordinary employees cannot access employee management', async ({ page }) => {
  await fixture(page, 'USER')
  await page.goto('/employees')
  await expect(page).toHaveURL(/\/dashboard$/)
  await expect(page.getByRole('button', { name: '删除', exact: true })).toHaveCount(0)
})

test('employee import uploads five-column Excel with a separate password and refreshes the list', async ({ page }, info) => {
  await fixture(page, 'SUPER_ADMIN')
  let uploaded = ''
  await page.route('**/api/employees/import', async route => {
    uploaded = route.request().postDataBuffer()!.toString()
    await page.route('**/api/employees', route => route.fulfill({ json: [
      { id: '000123', name: '导入员工', phone: '013800000000', role: 'USER', enabled: true, canOperate: false },
    ] }))
    return route.fulfill({ json: { inserted: 1 } })
  })
  await page.goto('/employees')
  await expect(page.getByRole('link', { name: '下载员工模板' })).toHaveAttribute('href', '/api/employees/template')
  await page.getByRole('button', { name: '批量导入员工', exact: true }).click()
  const dialog = page.getByRole('dialog', { name: '批量导入员工' })
  await dialog.getByRole('button', { name: '开始导入' }).click()
  await expect(dialog.getByRole('alert')).toHaveText('请选择员工 Excel 文件')
  await dialog.locator('input[type="file"]').setInputFiles({ name: 'employees.xlsx', mimeType: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet', buffer: Buffer.from('fixture-workbook') })
  await dialog.getByRole('button', { name: '开始导入' }).click()
  await expect(dialog.getByRole('alert')).toContainText('至少 10 个字符')
  await dialog.getByLabel('本批员工初始密码').fill('test-import-password')
  await page.screenshot({ path: `../docs/screenshots/employees-import-${info.project.name}.png`, fullPage: true, animations: 'disabled' })
  await dialog.getByRole('button', { name: '开始导入' }).click()
  await expect(dialog).toBeHidden()
  await expect(page.getByRole('row').filter({ hasText: '000123' })).toBeVisible()
  expect(uploaded).toContain('name="file"; filename="employees.xlsx"')
  expect(uploaded).toContain('name="initialPassword"')
  expect(uploaded).toContain('test-import-password')
  await page.getByRole('button', { name: '批量导入员工', exact: true }).click()
  await expect(dialog.getByLabel('本批员工初始密码')).toHaveValue('')
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBeTruthy()
})

test('invalid employee import shows row errors and allows retry', async ({ page }) => {
  await fixture(page, 'ADMIN')
  await page.route('**/api/employees/import', route => route.fulfill({ status: 400, json: { message: '第 2 行：学号已被占用\n第 3 行：管理员只能导入普通员工' } }))
  await page.goto('/employees')
  await page.getByRole('button', { name: '批量导入员工', exact: true }).click()
  const dialog = page.getByRole('dialog', { name: '批量导入员工' })
  await dialog.locator('input[type="file"]').setInputFiles({ name: 'employees.xlsx', mimeType: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet', buffer: Buffer.from('fixture-workbook') })
  await dialog.getByLabel('本批员工初始密码').fill('test-import-password')
  await dialog.getByRole('button', { name: '开始导入' }).click()
  await expect(dialog.getByRole('alert')).toContainText('第 2 行')
  await expect(dialog.getByRole('alert')).toContainText('第 3 行')
  await expect(dialog.getByRole('button', { name: '开始导入' })).toBeEnabled()
  await dialog.getByRole('button', { name: '取消', exact: true }).click()
  await expect(page.getByRole('row').filter({ hasText: '001234' })).toBeVisible()
})
