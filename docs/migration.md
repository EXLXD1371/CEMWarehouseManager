# 历史迁移与回滚

## 当前策略：清空借还记录，保留设备和账号

2026-12-07 用户最新确认：“清空所有新旧借还记录，保留设备和账号”。这项明确指示覆盖此前保留历史流水的迁移策略。下文旧版导入操作仅为历史实施记录，当前系统已移除旧流水导入、回滚入口及对应 HTTP 接口；`/history` 现在展示新版逐件借出、归还流水。

清空工具为 `scripts/clear-loan-records.py`，必须先停止应用，使用私有环境变量注入数据库凭据。工具先生成完整 SQL 备份，再在一个事务中清空 `loan_item`、`loan_order`、`legacy_record`、`borrower`；保留设备、员工、仓库、分类、部门及非借还原始快照，并核对保留表内容的 SHA-256。迁移批次标记为已清空，原离线导入器拒绝对该批次重新导入或执行旧迁移回滚，避免恢复已明确删除的流水。

本次备份与对账记录位于 `.local/record-reset/production/`；副本清空及完整备份恢复演练位于 `.local/record-reset/rehearsal/`。这些文件包含私有数据，不进入 Git。原始 SQL 导出与旧版代码不修改。

若确需恢复清空前状态，停止应用，将 `before-clear.sql` 恢复到隔离副本，核对报告中的表数量与保留表校验值后再决定恢复正式库；整库恢复会覆盖备份之后新增的业务数据，不能直接当作日常撤销。配套应用备份为 `.local/record-reset/application-before.jar`。当前借还流水由新版设备明细中的实际借出/归还时间生成，一件设备借出记一条、归还再记一条，待借出明细不产生流水。

## 原则

必须先备份实际旧库，恢复到隔离副本后演练。仓库中两份 `warehouse_manager.sql` 是示例，不能代替实际数据。IDEA 实体包含 `applicantName/userPhone`，实际 SQL 可能缺列；导出时存在则保留，不存在则为 NULL。

`export-legacy.py` 与历史流水页只迁移历史流水，不从旧数量推断当前可借库存，不自动配对借出与归还。通常当前资产应通过核对后的 Excel 模板导入，当前在外设备须结合实物盘点单独登记；不能把历史导入当作当前库存重建。

另提供 `migrate-legacy.py` 完整离线导入器。本次用户明确指定 `old_ver/warehouse_manager.sql` 为实际旧库导出，并确认所有设备当前库存为 1、只保留现有 `LinXiudeng` 登录账号，已按下文的专用策略完成迁移。该文件与旧版 IDEA/Eclipse 子目录中的两份示例 SQL 不同。

## 准备与只读导出

1. 用管理员已有的备份流程备份实际旧库（例如 `mysqldump --single-transaction --routines --triggers`，通过本地 MySQL option 文件提供凭据）。验证备份可恢复，再恢复为副本。
2. 为副本配置只读账号，设置进程环境变量 `LEGACY_DB_HOST`、`LEGACY_DB_PORT`、`LEGACY_DB_NAME`、`LEGACY_DB_USER`、`LEGACY_DB_PASSWORD`。
3. 如能可靠核对员工编号，准备 `.local/employee-map.json`，键为旧员工主键、值为新员工学号。没有可靠映射就不填写，不能把旧 `userid` 自动当作借用人或操作员工。
4. 使用本机 Python 安装 `scripts/requirements.txt` 后导出到新的目录：

```powershell
python scripts/export-legacy.py --source actual-warehouse.record --output .local/migration-001 --employee-map .local/employee-map.json
```

工具使用只读一致性快照事务查询 `record` 全部字段，按原主键排序，每 1000 条一个 JSON 文件；不会写数据库。`--source` 必须是稳定来源身份，重复导出不能换名来绕过幂等校验。

导出的 `reconciliation.json` 包含源总量、导出总量、分片记录数、SHA-256 和异常设备编号。原始数量（包括负数）、原始时间、缺失字段均保留。七位设备编号在导入时仅补一个前导零，八位保持；其他编号只报告异常，原流水仍保留。

## 导入与对账

超管进入“历史流水”，逐个选择 `records-*.json`，下载每次对账报告。每个文件为一个数据库事务；若任何记录非法或已存在同来源同主键但原文变化，则该文件全部回滚。完全相同的原文会跳过，不会重复插入。

核对：

- 导出 `sourceCount = exportedCount = 各分片条数总和`。
- 每次导入 `submitted = inserted + skipped`，初次全部完成后 `sourceTotal` 应等于源总量。
- 重跑相同文件，`inserted = 0` 且总量不变。
- 抽查原始设备号、映射号、历史数量、原员工编号、姓名/电话/时间的缺失情况。
- 核对所有异常：无效设备号、缺失设备与员工引用。缺失引用不丢弃流水。
- 导入前后新版设备总数和活动借出明细数量应保持不变。

迁移 JSON 的规范化字段与 `raw` 一起保存；不要手工修改导出文件来制造姓名、时间或归还关系。如需纠正已导入字段，应先按原报告回滚对应批次，再用经过核对的完整文件重新导入。

## 回滚

在历史流水页填写对账报告的 `batchId` 并确认回滚。只删除这一批首次插入的历史记录；重复导入跳过的旧记录不属于新批次。回滚不改动设备、员工、借用单或当前库存。

每个导入文件独立生成批次号，批量演练时保留所有报告，按报告逐批回滚。恢复整库属于独立运维操作，应先停止服务、备份新版库，再由管理员执行；不要回滚或清空旧生产库。

## 数据结构迁移

Flyway V1 建表，V2 从资产编码表 E/F/G 列生成仓库分类及编号提示，V3 增加完整迁移批次与来源快照表。已经执行的 Flyway 文件不可编辑；后续变更新增版本。正式上线前必须在目标 MySQL 8.4 / 用户选择的本机版本执行并检查 Hibernate schema validation。

脚本 `extract-catalog.py` 可重建分类 SQL 和 `.runtime/asset-source-review.json`，只适合尚未上线前的核对；上线后请生成新版本迁移，不覆盖已执行 V2。

## 2026-12-07 完整离线迁移

实际来源：用户提供的 `old_ver/warehouse_manager.sql`，SHA-256 为 `96b7e8ccaed17bf3efa03a386746c022f921e5467ea8324f32edffce9476f909`。源文件保持原样，完整副本和导入前新版数据库备份存于 `.local/migrations/20261207_210220/`。该目录包含敏感原始数据，已被 Git 忽略。

| 旧表 | 数量 | 新版处理 |
| --- | ---: | --- |
| goods | 273 | 设备编号补为八位，名称和备注原样保留，购买日期缺失则为 NULL |
| record | 242 | 全部进入历史流水；126 条数量 -1、116 条数量 1 均原样保留 |
| storage | 4 | 核对既有仓库编码并保存旧表原文与映射 |
| goodstype | 43 | 核对既有分类编码并保存旧表原文与映射 |
| menu | 6 | 保存旧配置快照，不替换新版路由或权限 |
| user | 6 | 不创建登录账号；仅保存不含密码的身份来源快照，操作员工映射留空 |

用户最终确认优先于中途建议：**只保留 `LinXiudeng`，不保留旧登录账号；所有设备当前库存为 1，原备注不变。** 因此 `03090501`、`03090511` 的旧库存 0 只保存在原文快照，新版均作为可用设备；`03090501` 的“报废”备注仍保留。此策略仅用于本次已确认的数据，不代表自动把未来所有零库存设备变为可借。

新增 `legacy_entity` 存放 332 条非流水来源快照，包括设备、仓库、分类、菜单和旧账号身份；`user.password` 明确排除，旧明文密码不会进入新版库。原始 SQL 和恢复的隔离源库仍完整保留。旧流水没有可靠归还配对，不生成新借用单，不推断预计归还时间。不存在的原操作员工编号 `2、26、44、45、47、48` 仍保留在流水原文中；所有旧员工到现登录账号的映射均留空，不把历史操作归给 `LinXiudeng`。

### 执行与复核

依赖为 `scripts/requirements.txt` 中的 PyMySQL。通过本地配置向进程注入 `LEGACY_DB_HOST/PORT/USER/PASSWORD`，不要把密码写入命令参数。源必须是已恢复并核验的 `warehouse_legacy_restore_*` 隔离库；目标只允许 `warehouse_manager_v2` 或 `warehouse_migration_rehearsal_*`。两者位于同一已配置 MySQL 实例。目标先由 Flyway 应用 V3。

```powershell
# 在已安装 PyMySQL 的 Python 环境执行；本次连接信息在 .local/legacy-migration.psd1。
$migrationConfig = Import-PowerShellDataFile .local/legacy-migration.psd1
foreach ($key in @('LEGACY_DB_HOST', 'LEGACY_DB_PORT', 'LEGACY_DB_USER', 'LEGACY_DB_PASSWORD')) {
    [Environment]::SetEnvironmentVariable($key, [string]$migrationConfig[$key], 'Process')
}
$migrationArgs = @(
    '--source-schema', 'warehouse_legacy_restore_20261207_210220',
    '--target-schema', 'warehouse_manager_v2',
    '--source-file', '.local/migrations/20261207_210220/source.sql',
    '--inventory-policy', 'reset-one',
    '--account-policy', 'keep-bootstrap-only'
)
python scripts/migrate-legacy.py @migrationArgs --action verify --report .local/migration-verify-new.json
```

`plan` 只读检查；`apply` 在一个数据库事务内导入设备、历史和来源快照；`verify` 逐项核对原文、编号、数量、时间、备注、映射及未涉及的业务表。每次指定新的报告文件以保留证据。实际导入前停应用、重新备份目标库，导入完成后再启动。脚本拒绝未跟踪的设备冲突、变化的来源文件和不同策略，不覆盖现有业务数据。

完整批次为 `ad7e7acf-5060-43e9-9440-34616dcd51b5`。报告中的 `inserted/skipped` 统计已处理的源行（574 行），不等同于新库物理插入行数；设备另有对应原文快照。正式重复导入 `inserted=0`、`skipped=574`，数据未重复。

### 完整批次回滚

完整迁移应使用离线脚本回滚，**历史流水页面的按钮只删除历史流水，不能回滚设备和来源快照**。停应用并先备份当前库，然后使用上述相同参数运行：

```powershell
python scripts/migrate-legacy.py @migrationArgs --action rollback --report .local/migration-rollback-new.json
```

脚本先核对所有已导入数据及其他业务表没有变化，再在一个事务内删除本批设备、历史、快照和批次记录，保留原有 `LinXiudeng`、仓库、分类等数据。导入后若已发生借还、资料修改或其他业务变化，脚本拒绝自动回滚，需按完整备份和后续变更另行制定恢复方案。V3 审计表结构保留，不修改已执行 Flyway 历史。

演练已验证：新版备份恢复后与原库逐表相同；中途注入 SQL 错误时整批回滚；重复导入不新增；来源变化拒绝导入；回滚恢复基线；再次导入通过。详细报告见本地目录中的 `rehearsal-*.json`、`production-import.json`、`production-repeat.json`、`production-verify.json` 和 `browser-verification.json`。
