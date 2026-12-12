# 化工学院传媒中心设备管理系统

新版初始实现位于 `frontend/`、`backend/` 和 `scripts/`。旧版 `old_ver/` 保持原样。

## 已实现

- [任务领用](docs/task-equipment.md)支持按次登记、查询和修改完成状态，分图片、视频、直播安排机位，可批量选择设备、导出 Excel 和打印 A4 任务单。

- 学号/联系电话登录、会话与 CSRF 防护、BCrypt 密码；三种角色、逐级管理权限、普通员工借还权限开关。
- 设备八位字符串编号、仓库分类联动、固定单件数量、归档和恢复、设备列表检索、最近借用链接。
- Excel 模板下载、导入前整批校验、重复编号/错误日期/未知分类报告；任何行失败则整批回滚。
- 独立借用人检索和部门复用，借用单保存借用人快照；操作员工由服务器确定。
- 先登记或直接借出，选择部分明细借出与分批归还；事务锁及唯一约束防止重复借出。
- 逾期按上海时区预计日期次日 `00:00:00` 起判断；未填写预计日期不推断逾期。
- 员工管理、个人资料、正方形头像、修改密码、桌面和手机页面。
- 独立历史流水导入、原文与编号映射保留、重复导入校验、对账报告、按迁移批次回滚。

当前不包含实际旧库数据。资产表的 4 个仓库、43 个分类已经写入 Flyway；273 条资产仅生成本地核对清单，未自动变成当前库存。

## 环境与版本

前端依赖精确版本见 `frontend/package.json` 与 `package-lock.json`。Node.js 至少 22.12（本机验证使用 24.21.0）。后端采用 Java 21、Spring Boot 4.0.10、Maven Wrapper 3.9.11、Apache POI 5.4.1；Spring Security/JPA/Flyway/MySQL 驱动由 Boot BOM 锁定。

目标数据库为 MySQL 8.4 LTS。按用户提供的本机连接，已在 MySQL 8.0.45 建立 `warehouse_manager_v2` 和 `warehouse_manager_test`，完成 Flyway、Hibernate 结构校验及真实并发借还测试。未升级或替换现有 MySQL 服务。

Java 21 可使用本机 `D:/Programming/IDE/IntelliJ IDEA 2025.3.1.1/jbr`。也可在本地配置中指定独立 JDK 21。

版本依据：[Spring Boot 4.0 系统要求](https://docs.spring.io/spring-boot/4.0/system-requirements.html)、[Boot 4 模块化说明](https://spring.io/blog/2025/10/28/modularizing-spring-boot/)、[Vite 环境要求](https://vite.dev/guide/)。

## 首次配置

1. 在目标 MySQL 实例建立独立新版数据库及独立测试库，参考 `scripts/create-databases.sql`；不要选择旧版数据库。
2. 将 `scripts/config.example.psd1` 复制到 `.local/config.psd1`，填写 `DB_URL`、`DB_USER`、`DB_PASSWORD`、`JAVA_HOME`。
3. 首次启动设置 `BOOTSTRAP_PASSWORD`，将需求指定的初始密码在本地填写。超管账号固定为 `LinXiudeng`；密码不内置于代码。账号已存在时不会重复重置密码，初始化后可清空该变量。
4. 在 `frontend/` 执行 `npm.cmd ci` 安装依赖。

`.local/`、`.runtime/`、上传文件、编译产物均已忽略。不要提交含凭据的配置或真实历史记录。

## 开发启动

从仓库根目录运行：

```powershell
powershell -ExecutionPolicy Bypass -File scripts/start-dev.ps1
```

后端监听 `127.0.0.1:9131`，Vite 监听 `0.0.0.0:9132` 并代理 `/api`。后台进程日志保存在 `.runtime/Backend.out.log`、`Frontend.out.log` 及对应错误日志。

浏览器访问 `http://<服务器局域网IP>:9132`。停止开发进程：

```powershell
powershell -ExecutionPolicy Bypass -File scripts/stop-dev.ps1
```

也可以在两个终端分别运行 `scripts/start-component.ps1 -Component Backend` 和 `-Component Frontend`，查看实时输出。

## 构建与部署

```powershell
powershell -ExecutionPolicy Bypass -File scripts/build.ps1
powershell -ExecutionPolicy Bypass -File scripts/start-production.ps1
```

需要后台运行时使用 `scripts/start-production.ps1 -Background`，日志位于 `.runtime/production.out.log` 和 `production.err.log`；使用 `scripts/stop-production.ps1` 停止这一应用进程。当前本机数据库凭据保存在忽略的 `.local/config.psd1`，应用和测试使用各自库范围的专用账号。后台部署与开发服务都默认使用 9132，切换到开发模式前先停止部署进程。

`build.ps1` 运行前端 lint、单元测试、TypeScript 检查与 Vite 构建，再执行后端 `clean package`。前端产物打包进 `backend/target/warehouse-manager-1.0.0-SNAPSHOT.jar`；部署脚本在 `0.0.0.0:9132` 提供同源页面及 `/api`，已设置已知前端路由的刷新回退。

直接在 `backend/` 执行 `mvnw.cmd package` 只会打包当时存在的 `frontend/dist`；完整发布请使用根目录构建脚本。

服务器防火墙需按实际私有局域网配置允许 TCP 9132。未自动更改本机防火墙。必须使用另一台局域网设备验证登录、借还及页面刷新；本机通过不能代替局域网验收。

## 验证

```powershell
# 基础测试、lint、类型检查和前端构建
powershell -ExecutionPolicy Bypass -File scripts/test.ps1

# 需先设置独立 TEST_DB_URL / TEST_DB_USER / TEST_DB_PASSWORD
powershell -ExecutionPolicy Bypass -File scripts/test.ps1 -WithDatabase

# 使用本机 Microsoft Edge 进行桌面/手机横竖屏浏览器测试
powershell -ExecutionPolicy Bypass -File scripts/test.ps1 -WithBrowser
```

独立命令：`frontend/` 的 `npm run dev/build/lint/test/test:e2e`；`backend/` 的 `mvnw.cmd test/package`。数据库测试仅在设置 `TEST_DB_URL` 时运行，并强制库名以 `_test` 结尾；测试数据会留在独立测试库供排查。

默认 Playwright 测试使用受控 API fixture 检验页面流程、部分归还请求与响应式布局，截图中的姓名、设备状态和统计值都是测试数据。另有真实服务器测试：设置进程环境 `APP_PASSWORD`（可选 `APP_USER`、`APP_URL`）后，在 `frontend/` 运行 `npx playwright test --config playwright.live.config.ts`，验证真实登录、分类读取、路由刷新和退出。该测试不写业务数据。实际验证结果见 [验证记录](docs/verification.md)。

## 数据迁移与业务约定

请阅读 [迁移说明](docs/migration.md) 和 [设计与接口说明](docs/design.md)。报废、停用、不出库等备注完整保存并在借用选择中显示，当前不根据备注自动制定借用规则；正式上线前仍需业务确认这些限制。
