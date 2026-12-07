import { test, expect, type Page } from '@playwright/test'
import type { Equipment, Employee } from '../src/types'

async function fixture(page: Page, role: Employee['role']) {
  const equipment: Equipment[] = [{ id: '01010101', name: '测试相机', categoryId: '0101', purchasedOn: null, remark: '原备注', quantity: 1, archived: false, available: true, lastLoanId: null, state: 'AVAILABLE', activeLoan: false }]
  const writes: { path: string; method: string; body: unknown }[] = []
  await page.route('**/api/**', async route => {
    const request = route.request(), url = new URL(request.url())
    const json = (body: unknown) => route.fulfill({ json: body })
    if (url.pathname === '/api/auth/me') return json({ id: '20260001', name: '设备管理员', role, enabled: true, canOperate: true })
    if (url.pathname === '/api/auth/csrf') return json({ token: 'csrf', headerName: 'X-CSRF-TOKEN' })
    if (url.pathname === '/api/catalog') return json({
      warehouses: [{ id: '01', name: '影像设备' }, { id: '02', name: '灯光设备' }],
      categories: [{ id: '0101', warehouseId: '01', name: '单反相机', hint: '顺序编号' }, { id: '0104', warehouseId: '01', name: '镜头', hint: '01E卡口\n02EF卡口\n03A卡口\n04RF卡口' }, { id: '0201', warehouseId: '02', name: '钨丝灯', hint: '顺序编号' }],
    })
    if (url.pathname === '/api/equipment') return json({ items: equipment, total: equipment.length, page: 1, size: 20 })
    if (url.pathname.startsWith('/api/equipment/') && request.method() === 'PUT') {
      const body = request.postDataJSON()
      writes.push({ path: url.pathname, method: request.method(), body })
      Object.assign(equipment[0]!, body, { available: body.state === 'AVAILABLE' })
      return json(equipment[0])
    }
    if (url.pathname.startsWith('/api/equipment/') && request.method() === 'DELETE') {
      writes.push({ path: url.pathname, method: request.method(), body: null })
      equipment.splice(0)
      return route.fulfill({ status: 204 })
    }
    return route.fulfill({ status: 404 })
  })
  return writes
}

for (const role of ['ADMIN', 'SUPER_ADMIN'] as const) {
  test(`${role} can recategorize, set states and delete with confirmation`, async ({ page }, info) => {
    const writes = await fixture(page, role)
    await page.goto('/equipment')
    const edit = () => page.getByRole('button', { name: '编辑', exact: true }).filter({ visible: true }).click()
    await edit()
    const dialog = page.getByRole('dialog', { name: '编辑设备' })
    const choose = async (label: string, value: string) => {
      await dialog.locator('.el-select').filter({ has: page.getByRole('combobox', { name: label, exact: true }) }).click()
      await page.getByRole('option', { name: value, exact: true }).click()
      await expect(page.getByRole('option', { name: value, exact: true })).toBeHidden()
    }
    await expect(dialog.locator('.equipment-code-hint')).toHaveText('顺序编号')
    await choose('设备分类', '镜头')
    await expect(dialog.locator('.equipment-code-hint')).toHaveText('01E卡口\n02EF卡口\n03A卡口\n04RF卡口')
    await expect(dialog).toContainText('编号将由 01010101 改为 01040101')
    if (role === 'ADMIN') await page.screenshot({ path: `../docs/screenshots/equipment-hints-${info.project.name}.png`, fullPage: true })
    await choose('设备仓库', '灯光设备')
    await choose('设备分类', '钨丝灯')
    await choose('设备状态', '损坏停用')
    if (role === 'ADMIN') await page.screenshot({ path: `../docs/screenshots/equipment-edit-${info.project.name}.png`, fullPage: true })
    await dialog.getByRole('button', { name: '保存设备', exact: true }).click()
    await expect(dialog).toBeHidden()
    expect(writes[0]).toMatchObject({ path: '/api/equipment/01010101', method: 'PUT', body: { id: '02010101', categoryId: '0201', state: 'DAMAGED', remark: '原备注' } })
    for (const [label, state] of [['在库不出库', 'INTERNAL'], ['已借出', 'BORROWED'], ['在库可用', 'AVAILABLE']]) {
      await edit()
      await choose('设备状态', label!)
      await dialog.getByRole('button', { name: '保存设备', exact: true }).click()
      await expect(dialog).toBeHidden()
      expect(writes.at(-1)).toMatchObject({ path: '/api/equipment/02010101', body: { state } })
      if (state === 'BORROWED') await expect(page.getByRole('button', { name: '删除', exact: true }).filter({ visible: true })).toBeDisabled()
    }
    const remove = () => page.getByRole('button', { name: '删除', exact: true }).filter({ visible: true }).click()
    await remove()
    const confirmation = page.getByRole('dialog', { name: '删除设备' })
    await expect(confirmation).toContainText('历史借还流水继续保留')
    await confirmation.getByRole('button', { name: '取消', exact: true }).click()
    expect(writes.filter(item => item.method === 'DELETE')).toHaveLength(0)
    await remove()
    await confirmation.getByRole('button', { name: '删除设备', exact: true }).click()
    await expect(page.getByText('共 0 件设备')).toBeVisible()
    expect(writes.at(-1)).toMatchObject({ path: '/api/equipment/02010101', method: 'DELETE' })
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBeTruthy()
  })
}

test('ordinary employees cannot edit or delete equipment', async ({ page }) => {
  await fixture(page, 'USER')
  await page.goto('/equipment')
  await expect(page.getByText('共 1 件设备')).toBeVisible()
  await expect(page.getByRole('button', { name: '编辑', exact: true })).toHaveCount(0)
  await expect(page.getByRole('button', { name: '删除', exact: true })).toHaveCount(0)
  await expect(page.getByRole('button', { name: '＋ 新增设备' })).toHaveCount(0)
})
