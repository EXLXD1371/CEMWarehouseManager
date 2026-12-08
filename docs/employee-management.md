# 员工删除与批量导入

## 使用

- 员工管理中的“删除”需二次确认。管理员只能删除普通员工；超管可删除普通员工和管理员，不能删除自己或超级管理员。
- 删除后从列表隐藏，禁止账号/电话登录及已有会话后续操作；历史操作员工姓名、编号和借还关联保留。删除不改变设备库存，其他有权限员工可继续归还设备。
- “下载员工模板”提供当前角色可用的 Excel 模板；也可使用仓库中的[通用模板](templates/employee-template.xlsx)。通用模板含管理员选项，实际导入仍以服务端权限为准。
- 模板五列为学号、姓名、联系电话、角色、是否有借出权限。全部必填，每批最多500行；学号和电话必须作为文本填写，禁止公式。模板的数据页没有示例员工，示例仅在说明页。
- 角色填“普通员工”或“管理员”，借出权限填“是”或“否”。管理员自带借出及归还权限；普通员工按该列设置借还权限。管理员只能导入普通员工。
- 上传前设置本批员工初始密码（至少10字符、UTF-8不超过72字节）。本批共用该密码，新账号默认启用；通知员工登录后自行修改。密码不进入 Excel，后端使用现有 BCrypt 哈希。
- 导入仅新增，不覆盖已有员工，已删除员工的账号/电话也保留占用。表内及库内账号/电话重复、交叉冲突、越权角色或字段错误时按行号报错，整批不写入；写入过程也在一个事务内。

## 数据库升级与回退

本次新增 Flyway `V6__employee_deletion.sql`，只向 `employee` 增加 `deleted BOOLEAN NOT NULL DEFAULT FALSE`。既有员工默认未删除，不改变其角色、密码、启用状态或历史关联。批量导入不增加数据库表。

部署前停止应用并备份新版数据库和原 JAR；在独立副本先运行 V6 并验证。新版 JAR 启动时由 Flyway 自动执行 V6，不能手工修改已执行的迁移文件或 Flyway 版本记录。

需要完整回退时，停止应用，先将升级前备份恢复到隔离库核对，再按维护流程恢复数据库和旧 JAR。整库回退会覆盖备份之后的业务，应先保存并核对后续数据；不要直接删除 `deleted` 列来“恢复”账号。日常页面不提供删除恢复入口。

误导入时可按原 Excel 的学号核对本次新账号，再在员工管理中删除；这会保留其已经发生的借还记录。不存在基于姓名批量删除或覆盖已有账号的回滚接口。

## 本次验证（2026-12-08）

- 后端49项测试通过，0失败、0跳过，包括独立 MySQL 中 V6、删除后的历史关联/后续归还、实际批量导入、整批校验失败不新增员工及角色权限。
- 模板测试核对五列表头、文本格式、角色下拉选项和空白数据页；导入测试覆盖前导零、权限、必填字段、公式、数字标识、重复/交叉身份、无效文件及密码。
- 员工管理18项 Playwright 测试通过，覆盖桌面、手机竖屏及横屏上的删除确认/取消、服务端拒绝后保留原行、导入文件与密码提交、逐行错误显示和普通员工访问限制。浏览器测试使用合成数据与模拟 API，不等同于真实浏览器对接数据库验收。
- 前端3项 Vitest、TypeScript/Vite 构建、ESLint及本次修改组件的 Prettier 检查通过。全量 `npm run lint` 的 Prettier 阶段仍报告9个既有文件的格式问题：App.vue、main.css、BrandLogos.vue、types.ts、DashboardView.vue、EquipmentView.vue、HistoryView.vue、LoansView.vue、LoginView.vue；本次未批量格式化无关文件。Vite 仍有既有主包体积提示。
- 本次未更新正在运行的正式服务或正式数据库，未做另一台局域网设备验收。部署后需按实际环境验收。
- 测试通过后已用 `mvnw.cmd package -DskipTests` 生成 `backend/target/warehouse-manager-1.0.0-SNAPSHOT.jar`，包含最新前端和 V6 迁移；打包步骤跳过测试，前述49项是此前实际执行的结果。

| 界面 | 桌面 | 手机竖屏 | 手机横屏 |
| --- | --- | --- | --- |
| 删除确认 | [截图](screenshots/employees-delete-super_admin-desktop.png) | [截图](screenshots/employees-delete-super_admin-mobile.png) | [截图](screenshots/employees-delete-super_admin-landscape.png) |
| 批量导入 | [截图](screenshots/employees-import-desktop.png) | [截图](screenshots/employees-import-mobile.png) | [截图](screenshots/employees-import-landscape.png) |
