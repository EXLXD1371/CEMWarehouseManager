# CEM-730XD 首次部署

`scripts/setup-server.ps1` 用于本次远程服务器的首次部署。默认源码目录为
`C:\Programs\Programming\Project\CEMWarehouseManager`，默认主机名为 `CEM-730XD`。
它不会导入旧库 `warehouse_manager`，不会修改全局 Java、Node.js 环境。

把脚本复制到远程源码的 `scripts` 目录，在远程管理员 PowerShell 中执行：

```powershell
Set-Location 'C:\Programs\Programming\Project\CEMWarehouseManager'
powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\setup-server.ps1 -CheckOnly -AllowLan
powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\setup-server.ps1 -AllowLan
```

若远程桌面的连接名称与实际计算机名不同，先执行 `$env:COMPUTERNAME` 核对，再使用
`-ExpectedComputerName '实际计算机名'`。不要为了通过检查在本机开发环境执行部署。

脚本执行顺序：

1. 校验目标计算机、源码、MySQL80 服务、9132 端口与现有配置；使用交互输入的 MySQL root 密码确认新版库尚不存在。
2. 从 Adoptium 官方 API 下载 Temurin JDK 21，从 Node.js 官方源下载 Node.js 24；核对 SHA-256 后解压到 `.local/tools`。选中的下载地址及校验值写入 `.runtime/server-setup/runtimes.json`。
3. 执行仓库已有的 `build.ps1`，包含前端 lint、Vitest、类型检查、构建和后端打包测试。没有设置测试数据库，不宣称数据库集成测试通过。
4. 提示设置并重复输入网站超管 `LinXiudeng` 的初始密码；再次输入 MySQL root 密码后创建 `warehouse_manager_v2` 及随机生成的专用数据库账号。网站密码与 MySQL root 密码是不同用途的凭据。
5. 写入 `.local/config.psd1`，只允许当前 Windows 用户、管理员和 SYSTEM 访问。数据库账号仅获新版库权限。JDBC 固定连接回环地址，允许本机公钥获取并禁用该回环数据库连接的 TLS；不要直接把此连接配置用于远程数据库。
6. 启动生产进程，等待服务响应，验证真实登录、当前身份、分类和仪表盘读取、前端 JS/CSS、前端路由刷新和退出。成功后清除配置文件中的初始网站密码。
7. 若指定 `-AllowLan`，添加仅限本地子网、Domain/Private 网络配置文件、指定 Java 程序的 TCP 9132 入站规则，不开放 MySQL 端口，也不修改网络配置文件或关闭防火墙。

MySQL root 密码不出现在命令行参数或网站配置中。短期 MySQL 客户端配置在受限文件中保存，使用完毕或脚本发生可捕获错误时删除。执行期间不要关闭 PowerShell；若进程被强制结束，检查并删除 `.runtime/server-setup/mysql-admin-*.cnf` 遗留文件。

新版数据库初始只有超管及 Flyway 初始化数据；旧设备、旧账户和历史流水不会自动迁移。迁移需要另行备份、演练与对账。

## 结果与失败排查

结果写入 `.runtime/server-setup/result.json`。启动日志为 `.runtime/production.out.log` 和 `production.err.log`。
只有脚本输出 `PASS: local website login...` 才表明服务器本机检查通过。
从另一台同一局域网设备打开脚本输出的 `http://服务器IP:9132`，实际登录并刷新设备页面后，才能确认局域网验收。
若服务器当前网络配置文件为 Public，脚本创建的规则不会开放访问，应由管理员按实际网络情况配置。

该脚本是首次安装流程，不会覆盖已有 `.local/config.psd1` 或接管已有新版库。
若建库阶段以后失败，不要删除配置或数据库来重试；配置中保存着生成的专用账号，需根据失败阶段继续修复。
MySQL 建库、建用户等 DDL 不支持整体事务回滚；可能留下新建库或专用账号，但不会触及旧库。

成功后日常启动命令：

```powershell
powershell -ExecutionPolicy Bypass -File scripts/start-production.ps1 -Background
```

停止命令：

```powershell
powershell -ExecutionPolicy Bypass -File scripts/stop-production.ps1
```

首次安装脚本不配置开机自动启动。使用下方一键部署脚本注册启动任务后，重启 Windows 无需手工启动。回退部署时先停止此项目进程；
保留新版库及配置以免丢失后续数据。若需取消局域网入口，管理员可删除本脚本创建的
`CEMWarehouseManager-LAN-9132` 防火墙规则。不需要恢复旧 Java/Node，因为全局环境未修改。

下载接口依据：[Adoptium 官方说明](https://adoptium.net/installation/ci-scripts/)、
[Node.js 官方 SHA-256 清单](https://nodejs.org/download/release/latest-v24.x/SHASUMS256.txt)。

## CEM-730XD 更新任务领用版并设置开机启动

适用于已经完成首次安装的服务器。在服务器项目目录拉取包含 V7、V8 的代码后，右键 [start-cem-tasks.cmd](../scripts/start-cem-tasks.cmd)，选择“以管理员身份运行”。也可通过向日葵单独传这一个文件到服务器桌面运行。脚本只接受 CEM-730XD，读取本机项目已有配置，不需要输入网站密码。

- 脚本从服务器当前 Git 提交导出副本构建，不包含未提交的改动。构建通过后注册计划任务，备份原 JAR，停止此项目原进程，备份业务库并替换 JAR。构建与备份在项目的 `.runtime\task-upgrade-时间戳\` 目录。请妥善保管其中的数据库备份。
- 计划任务 `CEMWarehouseManager-9132` 使用 SYSTEM 身份，在系统启动约 20 秒后运行。它等待 MySQL80 和本机数据库就绪，启动已部署的 JAR，检查接口，并随服务保持运行。开机不拉取代码、不重新构建、不需要登录桌面。请限制项目目录、脚本、JDK 和 JAR 的写入权限，仅允许可信管理员维护。
- 首次部署会立即触发该任务。看到 `AUTO-START OK` 表示注册已核对，最后绿色 `PASS: CEM-730XD` 表示当前服务及 V7、V8 验证通过。可在服务器访问 [任务领用](http://127.0.0.1:9132/tasks)。已验证版本再次运行会复用原包。该检查不包含实际重启和跨设备访问。
- 启动日志位于 `.runtime\cem-startup\boot.log` 和 `.runtime\production.out.log`。如果新版本启动后失败，请先核查迁移状态，再决定如何恢复，勿直接覆盖业务库。
- 关闭开机启动可在 Windows 任务计划程序库中禁用该任务。需要立即停服时使用上述停止命令。再次运行一键部署脚本会重新启用任务。

## 验证范围

本地检查仅覆盖 PowerShell 语法、目标主机保护、配置转义/读取及下载哈希处理。
远程下载、构建、数据库创建、网站运行与局域网访问，须以服务器实际执行结果为准。

## 2026-12-08 远程执行结果

- 目标为 CEM-730XD 的 `C:\Programs\Programming\Project\CEMWarehouseManager`。
- 首次构建被 17 个前端文件的 Prettier 格式检查阻止。已在远程 `.runtime/frontend-before-format-*.zip` 备份源码，执行 `npm run format` 后重新通过 lint。
- 使用项目专用 JDK 21、Node.js 24 完整构建，后端实际输出 `BUILD SUCCESS`，前端资源已包含在部署 JAR 中。未配置独立 MySQL 测试库，本轮不宣称数据库集成测试通过。
- 首次部署流程完成新版库与专用账号配置，应用在 9132 启动；脚本实际输出 `PASS: local website login, database reads, assets, route refresh and logout.`。旧库未迁移或修改，新版库中设备及历史记录初始为空。
- 服务器浏览器通过 `http://192.168.1.153:9132` 正常显示登录页。网站超管为 `LinXiudeng`，密码由用户指定，不记录在文档中。
- 当前服务器网络类别为 Private；部署脚本成功创建仅限本地子网、Domain/Private 的 TCP 9132 防火墙规则。没有配置开机自动启动，重启后需运行本文启动命令。
- 当前操作电脑的直连请求未成功获得 HTTP 响应，绑定 WLAN 后连接超时。用户表示暂无另一台同局域网设备可测试，因此跨设备登录、路由刷新及借还操作验收仍待完成。
- 服务器执行报告位于 `.runtime/server-setup/result.json`，运行日志位于 `.runtime/production.out.log` 与 `.runtime/production.err.log`。

## 2026-12-08 远程设备导入

用户要求导入设备后，已在 CEM-730XD 执行 `scripts/import-server-equipment.ps1 -Apply`。
实际来源为远程 `warehouse_manager.goods`，共 273 件；目标为 `warehouse_manager_v2`。
正式导入前已完整备份源库和目标库，恢复到独立副本，完成导入、重复执行、回滚及再次导入验证。

- 正式库实际返回 `VERIFIED 273 273`：设备总数 273、可用数 273。
- 服务器浏览器刷新工作台后显示设备总数 273、在库可用 273、借出未还 0、逾期待还 0；设备资产页正常显示中文名称及 `01010101` 等保留前导零的编号。
- 逐件比对八位编号、名称、分类和备注；缺失购买日期保持 NULL。
- 沿用已确认的该批数据库存统一为 1 的政策；原数量和原编号保存在 273 条 `legacy_entity` 快照中。脚本限定零库存仅为 `03090501`、`03090511`，否则拒绝导入。
- 非设备业务表导入前后备份哈希一致；没有导入旧账号及旧借还流水，没有修改旧库。
- 远程备份及证据目录：`.runtime/equipment-import-20261208131304/`，包括 `source.sql`、`production-before.sql`、`production-after.sql`、`result.json` 和各阶段验证记录。目录权限仅限当前用户、管理员及 SYSTEM；临时数据库凭据文件已由 finally 清除。
- `rollback.sql` 仅用于本批导入的回退，已在副本实测。正式回退前必须停止业务写入，检查导入后是否有设备编辑、归档、删除或借还，并保留当前备份；不能直接覆盖后续业务数据。

此结果属于服务器本机和真实 MySQL 导入验证，不替代另一台局域网设备的访问验收。

## 2026-12-08 重新构建并上线员工管理更新

服务器拉取提交 `6505d129cee637e1001bbb74f6ec164431b900da` 后，已在原目录重新构建并重启生产服务。员工删除及Excel批量导入代码已打包进入新版JAR，正式库V6迁移成功，登录页、CSRF和前端资源检查通过。

更新前备份位于 `.runtime/employee-upgrade-20261208-143010/`，包括旧JAR、源码和正式库；最终核验报告为该目录的 `result.json`。升级前后比对确认273件设备、4个员工及其他已有数据保留。后端41项测试通过，8项独立MySQL测试跳过；前端检查、3项单元测试和构建通过。细节及验证限制见[验证记录](verification.md#2026-12-08-远程服务器员工功能更新)。
