import { describe, expect, it } from 'vitest'
import { newGroup, validateTask, type Details } from './task'

function plan(): Details {
  return {
    activity: {
      title: '校园开放日',
      location: '礼堂',
      startsAt: '2026-12-18T12:00',
      level: '校级',
      leader: { name: '小周', phone: '00123' },
      participants: [],
      groups: [newGroup('直播')],
    },
    assets: [],
  }
}

describe('任务领用', () => {
  it('按类型分别检查交付时效和直播机位数量', () => {
    const details = plan()
    const groups = details.activity.groups
    expect(validateTask(details)).toBeUndefined()
    groups.push(newGroup('图片'), newGroup('视频'))
    expect(validateTask(details)).toContain('图片时效')
    groups[1].deadline = '当天'
    expect(validateTask(details)).toContain('视频时效')
    groups[2].deadline = '次日 18:00 前'
    expect(validateTask(details)).toBeUndefined()
    groups[0].live!.fixed = -1
    expect(validateTask(details)).toContain('直播')
  })
  it('未列入设备清单的编号不能分配给机位', () => {
    const details = plan()
    details.activity.groups[0].positions.push({
      name: '主机位',
      owner: '小周',
      storage: 'SD',
      duty: '全景',
      equipmentIds: ['01010001'],
    })
    expect(validateTask(details)).toContain('清单')
    details.assets.push({ id: '01010001', name: '相机', remark: null })
    expect(validateTask(details)).toBeUndefined()
  })
})
