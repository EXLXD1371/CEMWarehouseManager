# 首版验证记录

日期：2026-12-07。所有命令在当前仓库执行，未修改 `old_ver/`，未连接或迁移实际旧库。

## 已执行

| 检查 | 结果 |
| --- | --- |
| Java 21 / Maven Wrapper 编译、单元、MVC 安全与真实 MySQL 测试 | 18 项全部通过，未跳过；使用独立 warehouse_manager_test |
| `npm run lint` | ESLint、Prettier 检查通过 |
| `npm test` | Vitest 3 项通过 |
| `npm run build` | Vue TypeScript 检查、Vite 生产构建通过 |
| `npm run test:e2e` | Microsoft Edge 下 9 项通过，覆盖 1440×1000、390×844、844×390 |
| `playwright.live.config.ts` 真实服务器测试 | 1 项通过；无 API mock，验证真实登录、分类读取、设备页面刷新、手机宽度和退出 |
| MySQL 初始化 | 本机 8.0.45；业务/测试库各 10 张表，V1/V2 迁移成功，Hibernate 结构校验通过 |
| 部署 JAR | 全量测试后重新打包，含前端资源和 V1/V2；已在 9132 端口启动并实际连接业务库 |
| PowerShell 启动/构建/测试脚本 | 语法解析通过，后台部署启动已执行；停止脚本仅语法检查 |
| 真实 HTTP smoke | 登录/退出、CSRF、个人资料越权字段拒绝、分类统计、Excel 模板下载、SPA 路由回退通过 |
| Python 导出/分类脚本 | 语法通过；只读解析源资产表；导出器缺失字段、员工映射、原始数量与原文保留断言通过 |
| 资产编号核对 | 273 条，格式异常 0，重复编号 0，未知分类前缀 0；4 个仓库、43 个分类，无重复分类键 |
| 本地配置忽略规则 | `.local/config.psd1`、运行日志、node_modules 和 target 均被 Git 忽略 |

后端测试覆盖七/八位旧编号转换、前导零、预计日期午夜边界、缺失预计日期、停用与权限撤销、管理员越权、个人资料权限隔离、编号分类一致性、部分归还、重复归还、跨单明细拒绝、设备重复借出拒绝、历史数量/NULL/映射保留、重复导入、变化原文拒绝、未登录和 CSRF 防护。

浏览器测试使用明确的 API fixture，验证登录流程、前导零显示、页面宽度、勾选一件只发送该明细、部分归还后其他明细继续逾期，以及无借还权限时不显示操作入口。**这不是与真实 MySQL 联通后的端到端验收。**

补充真实联调：`MySqlWorkflowTest` 在独立测试库验证部分归还、重复归还拒绝、借用人与员工分离以及两个员工并发借出同一设备。初次测试暴露等锁后读取旧快照的问题，改为服务层 `READ_COMMITTED` 后通过；最终断言一单借出成功、另一单仍待借出。真实浏览器测试独立于上述 fixture，已通过业务库的实际登录、读取及退出；未向业务库插入测试设备。

截图检查后，手机设备和借还明细改为卡片，避免固定操作列挤压设备名称；卡片选择与桌面表格选择共用同一状态。归还截图等待确认框关闭，避免动画遮挡。

## 截图

以下均为浏览器测试数据，统计数字不是实际库存。

| 页面 | 桌面 | 手机竖屏 | 手机横屏 |
| --- | --- | --- | --- |
| 登录 | [截图](screenshots/login-desktop.png) | [截图](screenshots/login-mobile.png) | [截图](screenshots/login-landscape.png) |
| 工作台 | [截图](screenshots/dashboard-desktop.png) | [截图](screenshots/dashboard-mobile.png) | [截图](screenshots/dashboard-landscape.png) |
| 设备资产 | [截图](screenshots/equipment-desktop.png) | [截图](screenshots/equipment-mobile.png) | [截图](screenshots/equipment-landscape.png) |
| 部分归还 | [截图](screenshots/partial-return-desktop.png) | [截图](screenshots/partial-return-mobile.png) | [截图](screenshots/partial-return-landscape.png) |

## 尚未执行

- 通过真实浏览器执行完整设备新增、借出和归还写流程（服务层实际数据库借还已验证）。
- 真实 Excel 文件写入数据库、头像文件上传、实际旧库导出/导入对账与回滚演练。
- 从另一台局域网设备访问，验证端口、防火墙、页面刷新及完整操作流程。

用户现已提供本机 MySQL 连接并授权创建数据库。已建立 `warehouse_manager_v2` 和 `warehouse_manager_test`，分别使用仅有对应库权限的专用账号，配置入口为 `.local/config.psd1`。用于初始化的临时 root 配置文件已删除。业务库初始化为 1 个超管、4 个仓库、43 个分类，设备和历史流水为 0；所有自动测试业务数据只在测试库中。

目标架构仍为 MySQL 8.4 LTS，本轮按用户选择验证现有 MySQL 8.0.45 的上述关键路径，没有安装、升级或替换 MySQL 服务。Navicat 的现有 localhost:3306 连接刷新后可查看新库。

## 构建提示

Vite 提示 Element Plus 主包超过 500 kB（gzip 约 349 kB），构建成功。页面已按路由拆包；后续可通过组件按需引入继续缩小首包。当前不影响局域网部署构建。

本机网页与数据库联调已通过，服务当前由后台 Java 进程运行；未配置 Windows 开机自启。防火墙未修改，另一台局域网设备访问仍待验收。

## 2026-12-07 界面标注修改

- 顶栏改为两行：第一行“化工学院传媒中心”，第二行小字“Chemical Engineering Media Studio”。删除截图红框标记的工作台介绍、四张统计卡片说明、最近借用说明和侧栏底部标语，并清理对应样式。
- `npm run lint`、`npm run build` 通过；现有 Playwright 检查 9 项通过，覆盖桌面 1440×1000、手机竖屏 390×844 和横屏 844×390。已更新上述工作台、设备资产和部分归还截图，人工查看桌面及手机竖屏工作台截图。截图仍使用测试数据。
- 已重新打包并重启本机 9132 服务，确认服务返回包含新中英文名称的前端资源；真实服务登录、分类读取、页面刷新、手机宽度和退出检查 1 项通过。
- 本次仅修改前端展示，后端打包使用 `-DskipTests`，未重新执行后端测试、Vitest 或另一台局域网设备验收。更新前的程序备份保存在本机忽略目录 `.runtime/ui-review/warehouse-manager-before-ui.jar`。

## 2026-12-07 登录页与系统 Logo 更新

- 登录页按用户提供的顺序横排传媒中心 Logo（Image #3）与“青蓝影像”（Image #2）；两张原图保存在前端资源目录。传媒中心原图为浅色透明图案，通过 CSS 显示为黑色，不添加绿色底色；“青蓝影像”保留原色。
- 按用户后续确认，登录后侧栏保留“化工传媒 / 设备管理中心”文字，仅将原绿色“化”字替换为原 Logo 左侧图标，以等比缩放及容器裁切显示；顶部中英文名称保留。
- 登录页红框文案替换为两行“严谨专业 / 追求卓越”，手机端同样分两行。桌面及手机登录页、工作台截图已人工查看；上方截图表中的各页面截图已更新。
- 最终代码通过 `npm run lint`、`npm run build`，桌面及手机横竖屏 Playwright 共 9 项通过。重新打包、重启本机 9132 服务后，真实登录、分类读取、路由刷新、手机宽度及退出检查 1 项通过。
- 本轮未重新执行 Vitest、后端测试或另一台局域网设备验收；后端仅用 `-DskipTests` 打包。更新前程序备份为 `.runtime/ui-review/warehouse-manager-before-brand.jar`。

## 2026-12-07 四个页面文案清理与旧库核对

- 删除设备资产、借出与归还、员工管理、历史流水四个页面标题下的标注说明文字。`npm run lint`、`npm run build` 通过，已打包并更新本机 9132 服务。
- 使用真实服务登录，在 1440×1000、390×844、844×390 三种尺寸访问上述四个页面，均无页面水平溢出并成功截图，退出成功。已人工查看设备资产桌面及历史流水手机截图。下表的仓库截图使用空数据展示，避免提交真实借用人信息；导入后的真实截图保存在本地迁移目录的 `screenshots/` 中。

| 页面 | 桌面 | 手机竖屏 | 手机横屏 |
| --- | --- | --- | --- |
| 设备资产 | [截图](screenshots/equipment-clean-desktop.png) | [截图](screenshots/equipment-clean-mobile.png) | [截图](screenshots/equipment-clean-landscape.png) |
| 借出与归还 | [截图](screenshots/loans-clean-desktop.png) | [截图](screenshots/loans-clean-mobile.png) | [截图](screenshots/loans-clean-landscape.png) |
| 员工管理 | [截图](screenshots/employees-clean-desktop.png) | [截图](screenshots/employees-clean-mobile.png) | [截图](screenshots/employees-clean-landscape.png) |
| 历史流水 | [截图](screenshots/history-clean-desktop.png) | [截图](screenshots/history-clean-mobile.png) | [截图](screenshots/history-clean-landscape.png) |

实际迁移来源为用户随后提供的 `old_ver/warehouse_manager.sql`，不是旧版子目录中的示例 SQL。已使用 `.local/legacy-migration.psd1` 中的连接访问本机 MySQL 8.0.45，恢复到隔离源库并完成正式导入；结果见下文。

已使用 `mysqldump --single-transaction --routines --triggers --events` 备份导入前的 `warehouse_manager_v2`，初始备份 SHA-256 为 `E37C1A65DED2D27ACB51BAB87AD4E026C2DA1158ED6D29BB77F80361D8665463`，恢复后与原库逐表一致。应用 V3 后、正式导入前另行停服务备份为 `.local/migrations/20261207_210220/target-immediately-before.sql`，SHA-256 为 `40B1F2ACEF36551E493DD8B3A964CD5E2966248A12139EC190C0070C1F9FB3B8`。

## 2026-12-07 实际旧数据导入结果

| 项目 | 验证结果 |
| --- | --- |
| 源 SQL 恢复 | 273 件设备、242 条流水、4 个仓库、43 个分类、6 个旧菜单、6 个旧账号；逐表数量与源文件一致 |
| 正式设备导入 | 273 件；八位编号保留前导零；原名、原备注保留，购买日期缺失为 NULL |
| 当前库存 | 按用户明确确认全部为 1，包括原库存为 0 的 `03090501` 和 `03090511`；原库存值仍保存在来源快照 |
| 历史流水 | 242 条全部保留，数量 -1 的 126 条、数量 1 的 116 条；原文、时间、缺失字段和操作人编号逐项对账通过 |
| 登录账号 | 仅有原 `LinXiudeng` 超管；6 个旧账号不创建登录身份，旧密码不进入新版库 |
| 来源信息 | 新增 332 条非流水来源快照；既有仓库、分类及其提示保留，旧字段与映射可追溯 |
| 借还关系 | 未从旧流水猜测配对，未生成新借用单或借用人；历史设备号无缺失引用，已删除员工的原编号保留 |
| 重复导入 | 正式重复导入新增 0，跳过 574 条源行，批次不变 |
| 故障与回滚演练 | 故意触发导入中途 SQL 错误后整批回滚；来源变化拒绝导入；完整回滚恢复基线；再次导入通过 |
| 后端测试 | `mvnw.cmd test` 共 18 项通过，0 失败、0 跳过，包含独立 MySQL 测试库和 V3 迁移 |
| 真实浏览器/API | 登录成功，读取全部 273 件设备和 242 条流水逐项检查；员工仅 1 个；工作台设备 273、可用 273、未还 0、逾期 0；退出成功 |
| 页面显示 | 四个页面的桌面、手机横竖屏共 12 次访问无水平溢出；实际截图在本地迁移目录，仓库内为不含真实借用人信息的展示截图 |

正式批次 `ad7e7acf-5060-43e9-9440-34616dcd51b5`，完整报告和备份保存在 `.local/migrations/20261207_210220/`。恢复源库与演练库保留以供复核。完整导入与回滚操作说明见 [迁移文档](migration.md)。服务已在 9132 重启并实际读取导入后的新版库。本轮未重跑 Vitest，另一台局域网设备访问仍未验收。

## 2026-12-07 两级筛选、借还流水改版与记录清空

用户随后明确要求“清空所有新旧借还记录，保留设备和账号”，以下结果为当前正式状态，覆盖上节的历史流水保留状态。

- 设备筛选改为“仓库 → 分类”，支持仓库下“全部分类”和清空筛选。手机下两列菜单不超出视口；横屏侧栏支持纵向滚动。
- “历史流水”改为“借还流水”：每件设备实际借出和归还分别生成一条记录，数量为 1，草稿不产生流水。列表按操作时间倒序，显示设备、借用人快照、部门、操作员工及当前归还状态；详情包含联系方式、借用时间、预计归还日期和两次交接信息，支持跳转借用单。
- 支持关键词、借出/归还、当前状态和操作日期范围筛选。日期范围包含首尾两日；缺少预计归还日期不推断逾期。旧 JSON 导入、批次回滚界面及对应接口已移除。
- 先在隔离副本中清空并核对，再完整恢复 SQL 备份；保留表校验一致，旧导入器重导被拒绝。演练证据在 `.local/record-reset/rehearsal/verification.json`。
- 2026-12-07 21:53:46 停服务备份后，在正式库事务中删除 242 条旧流水。原新版借用单、明细和借用人均为 0，清空后仍为 0。273 件设备、1 个员工账号、4 个仓库、43 个分类、7 个部门与 332 条非借还来源快照逐表内容校验不变。
- 正式备份 `.local/record-reset/production/before-clear.sql`，SHA-256 `ce3e4ff586a2b01e6a395d604b3d6bcb24dad7446497c7dc7ff00e93f54897ca`；清空批次 `9819c266-45ea-40b0-8907-a77a83e5b3fa`。设备原编号、备注、数量和账号密码哈希均保留。
- 前端 lint、build 与 3 项 Vitest 通过；12 项 Playwright 在桌面、手机横竖屏通过，覆盖仓库/分类/清空筛选、部分归还、流水详情、操作/状态/日期筛选与权限。构建仍有已有的主包体积提示。
- 后端 `mvnw.cmd test` 26 项通过、0 失败、0 跳过，包括独立 MySQL 中的部分借出/归还流水、逾期边界、权限及旧接口移除。之后打包使用 `clean package -DskipTests`，没有将跳过测试的打包结果当作测试通过。
- 已部署到 9132，在实际数据库上登录，核对 273 件设备全部可用、唯一账号 `LinXiudeng`、0 借用单、0 流水。真实桌面、手机横竖屏分别验证分类和整仓库筛选、页面无水平溢出、无浏览器脚本错误；证据 `.local/record-reset/production/browser-verification.json` 与同目录截图。真实库未写入演示借还数据。
- 另一台局域网设备访问仍未验收；本次浏览器验收均在服务器本机完成。

下表截图使用合成测试数据展示新版布局，正式系统当前为空流水。

| 页面 | 桌面 | 手机竖屏 | 手机横屏 |
| --- | --- | --- | --- |
| 仓库与分类二级菜单 | [截图](screenshots/equipment-filter-desktop.png) | [截图](screenshots/equipment-filter-mobile.png) | [截图](screenshots/equipment-filter-landscape.png) |
| 新版借还流水 | [截图](screenshots/movements-desktop.png) | [截图](screenshots/movements-mobile.png) | [截图](screenshots/movements-landscape.png) |

## 2026-12-07 设备分类编辑、状态与删除

- 编号提示逐项读取资产 Excel 的 E/F/G 列，V5 为全部 43 个分类更新 G 列原文；单反相机为“顺序编号”，镜头为 4 行卡口提示，插排为“顺序编号（00）”，不追加原通用说明。原 Excel 和已执行的 V1～V3 未修改。
- 管理员和超管可修改仓库、分类、后四位编号及状态；前四位随分类联动，服务器校验编号和分类一致并拒绝重号。保存改编号时更新借还明细关联，旧编号保留不复用；借出时保存编号/名称快照，后续改名、改分类、删除均不改写历史交接内容。
- 新增在库可用、损坏停用、在库不出库、已借出四种状态。后三种均不可再次借出。手动已借出不生成流水；实际存在未归还明细时禁止手动改成其他状态，必须走归还流程。正常归还恢复在库可用。工作台已借出设备数包含手动标记，逾期统计仍依据真实借用单。
- 新增有确认提示的设备删除，普通员工无权限；后台执行逻辑删除，从列表/资产统计排除，保留历史。借出未还（含手动已借出）不能归档或删除。归档可以恢复，恢复损坏/不出库设备不会错误变为可借。
- V4 在独立测试库实际执行，新增状态与逻辑删除字段、借还设备快照字段，既有明细按关联设备回填快照。真实 MySQL 测试覆盖权限、不可借状态、未还保护、改分类后的归还、历史快照、删除后流水保留、编号冲突及普通员工直接调用服务被拒绝。
- `mvnw.cmd test` 共 30 项通过，0 失败、0 跳过。前端 lint、TypeScript/Vite build 通过；21 项 Playwright 在桌面、手机竖屏、横屏通过，包括两种管理员角色的状态切换、改分类、删除取消/确认和普通员工入口限制。提示测试按行比较，兼容 Windows 的 CRLF。已有主包体积提示仍存在。
- 正式更新前停服务完整备份到 `.local/equipment-upgrade/before.sql`，SHA-256 `9e7675099ae580aca633115a9462e8129830031ddb7dc87862a7d5a1cb57ae16`。旧应用为同目录 `application-before.jar`，测试结果保存在 `test-reports/`。随后 `clean package -DskipTests` 打包并启动 9132，正式库 V4/V5 成功应用。
- 正式迁移逐表核对：273 件设备、1 个账号及其他既有字段保持原值；仅增加新字段、更新分类提示。43 个分类提示逐行与 Excel 核对通过。证据 `.local/equipment-upgrade/verification.json`。本次没有自动将“报废”“不出库”等原备注推断成新状态。
- 更新后真实登录 9132：在桌面、手机横竖屏打开设备编辑，检查仓库/分类可编辑、镜头提示逐行一致、四种状态均可选择、删除入口可见。取消测试编辑后逐项核对 273 件设备完全未变，流水仍为 0，无浏览器脚本错误。报告与实际截图保存在 `.local/equipment-upgrade/browser-verification.json` 及同目录。另一台局域网设备仍未验收。
- 回退时先停止应用，将备份恢复到隔离库核对，再决定恢复正式库和旧 JAR；整库恢复会覆盖备份之后的新业务数据。不得直接删改 Flyway 版本记录来回退。

以下为合成设备数据的交互截图：

| 页面 | 桌面 | 手机竖屏 | 手机横屏 |
| --- | --- | --- | --- |
| Excel 分类编号提示 | [截图](screenshots/equipment-hints-desktop.png) | [截图](screenshots/equipment-hints-mobile.png) | [截图](screenshots/equipment-hints-landscape.png) |
| 编辑仓库、分类和状态 | [截图](screenshots/equipment-edit-desktop.png) | [截图](screenshots/equipment-edit-mobile.png) | [截图](screenshots/equipment-edit-landscape.png) |

## 2026-12-08 员工删除、Excel模板与批量导入

新增员工逻辑删除、账号及旧会话访问限制、分级管理权限，以及五列员工 Excel 模板和整批事务导入。后端49项测试（含独立 MySQL）、员工管理18项浏览器测试、前端3项 Vitest及构建通过。全量格式检查仍有9个既有文件的问题，本次修改的员工组件格式和 ESLint 通过。

详见[员工管理说明、迁移与回退、验证截图](employee-management.md)，可直接下载[员工Excel模板](templates/employee-template.xlsx)。本次未更新正式服务或正式数据库，局域网跨设备验收尚未执行。

## 2026-12-08 远程服务器员工功能更新

用户在 CEM-730XD 拉取源码后，明确授权通过向日葵操作远程 PowerShell 执行备份、重建和重启。本次已完成远程正式更新，覆盖上节“未更新正式服务”的部署状态。

- 远程目录为 `C:\Programs\Programming\Project\CEMWarehouseManager`，源码提交为 `6505d129cee637e1001bbb74f6ec164431b900da`。使用服务器项目专用 Node.js 24.23.0、Temurin JDK 21.0.13.1，未修改全局运行环境。
- 停服务后备份旧 JAR、前端源码和正式数据库到 `.runtime/employee-upgrade-20261208-143010/`。`EmployeesView.vue` 的格式检查问题在源码备份后修正；未更改业务逻辑。
- `scripts/build.ps1` 完整执行，前端 lint、3项 Vitest、类型检查和 Vite 构建通过；后端 `clean package` 返回 `BUILD SUCCESS`。后端共49项，41项通过，0失败、0错误，8项 MySQL 集成测试因服务器未配置独立测试库而跳过。Vite仍有主包体积提示。
- 新版进程在9132启动，正式库 Flyway V6 `employee deletion` 成功。服务器本机登录页、CSRF接口和入口JS/CSS返回正常。
- 更新前后完整SQL备份中，除员工表及Flyway版本表外的数据INSERT语句逐项一致；员工原有字段单独逐项一致。最终核对：设备273、员工4、分类43、仓库4、部门7、设备来源快照273、导入批次1；借用人、借用单、明细及旧流水均为0。
- 初次数量汇总中的 PowerShell 单行输出解析问题已在最终复核中更正；原始结果保存在 `result-initial.json`，最终可信结果为同目录 `result.json`，并保留 `database-before.sql`、`database-after.sql`、`application-before.jar` 和 `update.log`。
- 本次没有创建或删除业务账号，也没有写入演示借还数据。未执行重新登录后的实际员工增删/导入操作，未进行另一台局域网设备访问验收。
