export interface Employee {
  id: string
  name: string
  phone: string | null
  role: 'SUPER_ADMIN' | 'ADMIN' | 'USER'
  canOperate: boolean
  enabled: boolean
  avatar: string | null
}
export interface Equipment {
  id: string
  name: string
  categoryId: string
  purchasedOn: string | null
  remark: string | null
  quantity: number
  archived: boolean
  available: boolean
  lastLoanId: number | null
  state: EquipmentState
  activeLoan: boolean
}
export type EquipmentState = 'AVAILABLE' | 'DAMAGED' | 'INTERNAL' | 'BORROWED'
export const equipmentStateLabels: Record<EquipmentState, string> = {
  AVAILABLE: '在库可用',
  DAMAGED: '损坏停用',
  INTERNAL: '在库不出库',
  BORROWED: '已借出',
}
export interface Catalog {
  warehouses: { id: string; name: string }[]
  categories: { id: string; warehouseId: string; name: string; hint: string }[]
}
export interface Borrower {
  name: string
  studentId: string
  phone: string
  department: string
}
export type ItemStatus = 'PENDING' | 'OUTSTANDING' | 'OVERDUE' | 'RETURNED' | 'RETURNED_LATE'
export interface LoanItem {
  id: number
  equipmentId: string
  equipmentName: string
  quantity: number
  status: ItemStatus
  checkedOutAt: string | null
  checkedOutBy: string | null
  returnedAt: string | null
  returnedBy: string | null
}
export interface Loan {
  id: number
  borrower: Borrower
  borrowedAt: string
  expectedOn: string | null
  createdAt: string
  createdBy: string
  pending: number
  outstanding: number
  returned: number
  items: LoanItem[]
}
export interface Page<T> {
  items: T[]
  page: number
  size: number
  total: number
}
export interface Movement {
  id: string
  orderId: number
  itemId: number
  operation: 'CHECKOUT' | 'RETURN'
  operatedAt: string
  operator: string | null
  equipmentId: string
  equipmentName: string
  quantity: number
  borrower: Borrower
  borrowedAt: string
  expectedOn: string | null
  checkedOutAt: string
  checkedOutBy: string | null
  returnedAt: string | null
  returnedBy: string | null
  status: Exclude<ItemStatus, 'PENDING'>
}
export const statusLabels: Record<ItemStatus, string> = {
  PENDING: '待借出',
  OUTSTANDING: '未归还',
  OVERDUE: '超时未归还',
  RETURNED: '已归还',
  RETURNED_LATE: '超时归还',
}
export const roleLabels = { SUPER_ADMIN: '超级管理员', ADMIN: '管理员', USER: '普通员工' }
export const timeText = (value: string | null) => value?.replace('T', ' ') || ''
