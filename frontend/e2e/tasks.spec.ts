import { expect, test, type Page } from '@playwright/test'
import type { Task, Asset } from '../src/task'

const equipment = [
  { id: '01010005', name: 'Canon EOS R6', remark: '含备用电池' },
  { id: '01040106', name: 'RF 24-70mm F2.8', remark: null },
  { id: '02020003', name: '三脚架', remark: '含快装板' },
]
const title = '学院年度表彰大会'
async function setup(page: Page, canOperate = true) {
  let task: Task | undefined
  await page.route('**/api/**', async (route) => {
    const req = route.request()
    const url = new URL(req.url())
    const reply = (json: unknown) => route.fulfill({ json })
    switch (url.pathname) {
      case '/api/auth/me':
        return reply({ name: '传媒员工', role: 'USER', id: '001', canOperate })
      case '/api/auth/csrf':
        return reply({ token: 'test', headerName: 'X-CSRF-TOKEN' })
      case '/api/equipment':
        expect(url.searchParams.get('state')).toBe('AVAILABLE')
        return reply({ items: equipment, total: 3, page: 1, size: 500 })
      case '/api/tasks/1/export':
        expect(url.searchParams.get('includeAssets')).toBe('false')
        return route.fulfill({ body: 'test', contentType: 'application/octet-stream' })
      case '/api/tasks/1/completion': {
        const { revision, completed } = req.postDataJSON()
        expect(revision).toBe(task!.revision)
        task!.completed = completed
        task!.revision++
        return reply({ revision: task!.revision, completed })
      }
      case '/api/tasks':
      case '/api/tasks/1':
        if (req.method() !== 'GET') {
          const { activity, assets } = req.postDataJSON()
          task = {
            id: 1,
            revision: task ? task.revision + 1 : 0,
            completed: task?.completed ?? false,
            createdBy: '传媒员工（001）',
            createdAt: '2026-12-12T10:00:00',
            details: {
              activity,
              assets: assets.map((a: Asset) => ({
                ...equipment.find((e) => e.id === a.id),
                remark: a.remark,
              })),
            },
          }
          return reply(task)
        }
        if (url.pathname === '/api/tasks/1') return reply(task)
        return reply({
          items: task
            ? [{ ...task, ...task.details.activity, leader: task.details.activity.leader.name }]
            : [],
          page: 1,
          size: 20,
          total: task ? 1 : 0,
        })
    }
    return route.fulfill({ status: 404 })
  })
  return () => task
}

test('任务创建、多选设备、机位、打印和完成状态', async ({ page }, info) => {
  const current = await setup(page)
  const button = (name: string) => page.getByRole('button', { name, exact: true })
  const fill = (name: string, value: string) =>
    page.getByPlaceholder(name, { exact: true }).fill(value)
  await page.goto('/tasks')
  await button('＋ 新建任务').click()
  await fill('填写活动名称', title)
  await page.getByText('院级', { exact: true }).click()
  await page.locator('input[type=datetime-local]').fill('2026-12-18T14:00')
  await fill('填写活动地点', '学生文化中心音乐厅')
  await fill('负责人姓名', '李晨')
  await fill('负责人联系方式', '13800000001')
  await button('＋ 添加人员').click()
  await fill('参与人员姓名', '陈雨')
  await fill('参与人员联系方式', '13800000002')
  await page.getByText('直播', { exact: true }).click()
  await expect(page.getByPlaceholder('图片交付时间或时限')).toHaveCount(0)
  await fill('填写具体项目', '摇臂')
  await page.getByRole('spinbutton').first().fill('1')
  await page.getByRole('spinbutton').last().fill('2')
  for (const kind of ['图片', '视频']) {
    await page.getByText(kind, { exact: true }).click()
    await fill(kind + '交付时间或时限', kind === '图片' ? '当日 18:00 前' : '次日中午前')
  }
  await button('选择设备').click()
  await page.getByRole('checkbox', { name: /01010005/ }).check()
  await expect(page.getByText(/已选 1 /)).toBeVisible()
  await page.getByText(/全选筛选结果/).click()
  await expect(page.getByText(/已选 3 /)).toBeVisible()
  await button('完成选择').click()
  for (const [i, kind] of ['图片', '视频', '直播'].entries()) {
    await button('＋ 添加' + kind + '机位').click()
    const position = page.locator('.position').nth(i)
    await position.getByPlaceholder('机位名称').fill(['侧机位', '主机位', '固定机位'][i])
    await position.getByPlaceholder('机位任务').fill(['领奖抓拍', '全程录制', '舞台全景'][i])
    await position.getByPlaceholder('机位负责人').fill(i ? '李晨' : '陈雨')
    await position.getByPlaceholder('存储介质或位置').fill('SD 128G')
    await position.locator('.el-select').click()
    await page.getByRole('option').filter({ hasText: equipment[i].id }).click()
    await page.keyboard.press('Escape')
    await expect(page.getByRole('option')).toHaveCount(0)
  }
  expect(
    await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth),
  ).toBeTruthy()
  await button('保存任务').click()
  await expect(page.getByRole('heading', { name: title })).toBeVisible()
  expect(current()?.details.assets).toHaveLength(3)
  expect(current()?.details.activity.groups.map((g) => g.positions[0].equipmentIds[0])).toEqual(
    equipment.map((e) => e.id),
  )
  await page.reload()
  await expect(page.locator('.device').first()).toHaveAttribute('title', '01010005')
  expect(
    await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth),
  ).toBeTruthy()
  await page.screenshot({
    path: '../docs/screenshots/task-detail-' + info.project.name + '.png',
    fullPage: true,
    animations: 'disabled',
  })
  if (info.project.name === 'desktop') {
    await page.locator('.device').first().hover()
    await expect(page.getByRole('tooltip')).toContainText('01010005')
    await page.mouse.move(0, 0)
  }
  await page.getByText('附设备清单').click()
  const download = page.waitForEvent('download')
  await button('导出 Excel').click()
  expect((await download).suggestedFilename()).toBe('任务领用单-1.xlsx')
  await page.emulateMedia({ media: 'print' })
  await expect(page.locator('.checklist')).toBeHidden()
  await expect(page.locator('.sidebar')).toBeHidden()
  await expect(page.locator('.device').first()).toBeVisible()
  await page.emulateMedia({ media: 'screen' })
  await page.getByText('附设备清单').click()
  await page.emulateMedia({ media: 'print' })
  await expect(page.locator('.checklist')).toBeVisible()
  if (info.project.name === 'desktop') {
    const pdf = await page.pdf({ preferCSSPageSize: true, path: info.outputPath('task.pdf') })
    expect(pdf.toString('latin1')).toMatch(/MediaBox\s*\[0 0 59[45][\d.]* 84[12]/)
  }
  await page.emulateMedia({ media: 'screen' })
  await page.getByText('← 任务领用记录').click()
  await expect(page.getByText('未完成', { exact: true })).toBeVisible()
  await page.locator('.el-switch').click()
  await expect(page.getByText('已完成', { exact: true })).toBeVisible()
  await page.reload()
  await expect(page.getByText('已完成', { exact: true })).toBeVisible()
  await expect(page.locator('.el-loading-mask:visible')).toHaveCount(0)
  await page.screenshot({
    path: '../docs/screenshots/tasks-' + info.project.name + '.png',
    fullPage: true,
    animations: 'disabled',
  })
  await page.locator('.el-switch').click()
  await expect(page.getByText('未完成', { exact: true })).toBeVisible()
  await page.getByText(title).click()
  await button('编辑任务').click()
  await fill('填写活动名称', '调整后的任务')
  await button('保存任务').click()
  await expect(page.getByRole('heading', { name: '调整后的任务' })).toBeVisible()
})
test('无操作权限的员工不能新建任务', async ({ page }) => {
  await setup(page, false)
  await page.goto('/tasks/new')
  await expect(page).toHaveURL(/\/tasks$/)
  await expect(page.getByText('＋ 新建任务')).toHaveCount(0)
})
