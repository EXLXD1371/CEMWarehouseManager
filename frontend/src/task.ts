export const kinds = ['图片', '视频', '直播'] as const
export type Kind = (typeof kinds)[number]
export interface Person {
  name: string
  phone: string
}
export interface Position {
  name: string
  duty: string
  equipmentIds: string[]
  storage: string
  owner: string
}
export interface Group {
  kind: Kind
  deadline: string | null
  live: { roaming: number; fixed: number; special: string } | null
  positions: Position[]
}
export interface Asset {
  id: string
  name: string
  remark: string | null
}
export interface Details {
  activity: {
    title: string
    startsAt: string
    level: string
    location: string
    leader: Person
    participants: Person[]
    groups: Group[]
  }
  assets: Asset[]
}
export interface Task {
  id: number
  completed: boolean
  revision: number
  createdAt: string
  createdBy: string
  details: Details
}
export interface Summary {
  id: number
  title: string
  startsAt: string
  leader: string
  completed: boolean
  revision: number
}

export function newGroup(kind: Kind): Group {
  return {
    kind,
    deadline: kind === '直播' ? null : '',
    live: kind === '直播' ? { roaming: 0, fixed: 0, special: '' } : null,
    positions: [],
  }
}

export function validateTask({ activity: a, assets }: Details) {
  if (!a.title.trim() || !a.level || !a.startsAt || !a.location.trim() || !a.groups.length)
    return '请填写活动名称、等级、时间、地点，并选择活动类型'
  if ([a.leader, ...a.participants].some((p) => !p.name.trim() || !p.phone.trim()))
    return '请填写负责人和参与人员的姓名及联系方式'
  const ids = new Set(assets.map((asset) => asset.id))
  for (const group of a.groups) {
    if (group.live) {
      if (
        ![group.live.roaming, group.live.fixed].every(
          (v) => Number.isInteger(v) && v >= 0 && v <= 999,
        )
      )
        return '直播游机和固定机位数量应为 0 至 999 的整数'
    } else if (!group.deadline?.trim()) return '请填写' + group.kind + '时效'
    for (const position of group.positions) {
      if (!position.name.trim()) return '请填写' + group.kind + '机位名称'
      if (position.equipmentIds.some((id) => !ids.has(id))) return '请核对机位设备和清单'
    }
  }
}
