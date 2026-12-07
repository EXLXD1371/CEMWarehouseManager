# 新版设计与接口

## 数据关系

`employee` 是登录与操作员工；`borrower` 是独立的现场借用人资料，不创建登录账号。`loan_order` 保存借用人姓名、学号、电话、部门快照，后续检索资料更新不影响历史快照。

`equipment.id` 为八位 `VARCHAR(8)`，数据库检查数字格式与分类前缀，接口严格验证八位数字。库存不使用可以累计的数量列；资产总数量恒为 1，在库可用由归档状态和活动借出明细决定。仓库用前两位，分类用前四位复合编码，避免不同仓库相同分类号冲突。

`loan_item` 保存逐件借出和归还时间、操作员工，数量恒为 1。没有借出时间的明细为待借出；待借出记录不占用实物，实际借出时重新校验在库。借出、归还在服务事务中锁定员工、借用单、按编号排序的设备行。数据库生成列 `active_equipment` 的唯一索引提供第二层防重复借出保护。

业务服务事务使用 `READ_COMMITTED`，确保等待设备锁之后的可借状态查询能够读到上一笔已提交借出；避免 MySQL 默认可重复读事务中的旧快照引发唯一约束冲突。该路径已通过本机 MySQL 的两个员工并发借出测试。背景见 [MySQL 一致性读取与锁定读取](https://dev.mysql.com/doc/refman/8.0/en/innodb-locking-reads.html)。

时间统一以 `Asia/Shanghai` 业务时区产生并保存为无小数秒的 DATETIME。借用时间由员工选择；预计日期可空。预计日期当日 23:59:59 仍不逾期，次日 00:00:00 起逾期。归还后是否超时依据实际归还时间固定判断，不随查询时间改变。

借用单显示待借出/已归还/未归还件数；只要存在超时未还明细就继续高亮。已归还设备可再次借出，但旧明细不能重复归还。

设备采用归档保留全部关联；正在借出的设备不能归档。员工采用停用保留操作记录。每次服务操作都重新从数据库读取当前权限，权限撤销和停用不会被旧登录会话绕过。管理员只能管理普通员工，超管可以管理管理员；超管自身不能在员工管理接口降级。个人资料 DTO 不包含角色、启用状态与操作权限字段，未知字段拒绝接收。

## HTTP 接口

接口统一以 `/api` 开头。登录使用表单 POST，其他写请求使用 JSON（文件上传除外）。先 GET `/auth/csrf` 获取 `token/headerName`，在写请求中发送对应请求头。登录成功后重新获取 CSRF；浏览器使用同源 HttpOnly 会话 cookie。

| 方法 | 路径 | 用途与权限 |
| --- | --- | --- |
| GET / POST / POST | `/auth/csrf`、`/auth/login`、`/auth/logout` | CSRF、登录、退出 |
| GET | `/auth/me`、`/dashboard`、`/catalog` | 当前员工、统计、仓库分类 |
| PUT / POST | `/profile`、`/profile/password`、`/profile/avatar` | 修改本人资料、密码、头像 |
| GET / POST | `/employees` | 员工列表、新增；管理员及以上 |
| PUT | `/employees/{id}` | 修改员工，严格遵守角色层级 |
| GET / POST / PUT | `/equipment`、`/equipment/{id}` | 检索与新增修改；写操作需管理权限 |
| POST | `/equipment/{id}/archive?archived=true` | 归档；传 false 恢复 |
| GET / POST | `/equipment/template`、`/equipment/import` | Excel 下载与导入；管理权限 |
| GET | `/borrowers?query=...`、`/departments` | 现场借用资料检索；借还权限 |
| GET / POST | `/loans` | 借用单列表、登记；登记需借还权限 |
| GET | `/loans/{id}` | 单据明细 |
| POST | `/loans/{id}/checkout`、`/loans/{id}/return` | `{ "itemIds": [1, 2] }`；借还权限 |
| GET / POST / DELETE | `/history`、`/history/import`、`/history/batches/{batchId}` | 管理员读取，超管迁移和回滚 |

列表支持 `query/page/size`；设备额外支持 `category/state`，借用单支持明细 `state`。size 为 1～500。当前规模以学院数百件设备为基础，部分列表在服务层汇总后分页；数据量显著扩大时需改为数据库投影和分页，避免重复查询。

历史 `legacy_record` 刻意不建立设备/员工外键，保留无法关联对象与原始字段。它不参与当前库存计算。单据尚未提供取消待借出明细功能；无需求依据时不自动删除待借记录。

## 待上线确认

- 实际旧库备份路径与上线备份流程；新版及测试库已在本机 MySQL 8.0.45 建立并验证关键路径。
- 报废、停用、不出库备注的明确限制，以及资产清单与现存实物核对。
- 实际旧库结构与数量含义、员工编号映射、历史数据缺失情况。
- 局域网其他设备访问及主机防火墙验收。
