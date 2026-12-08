# Equipment-only import on the CEM server. No legacy accounts or loan records are imported.
[CmdletBinding()]
param([switch]$Apply)
$ErrorActionPreference = 'Stop'
if ($env:COMPUTERNAME -ine 'CEM-730XD') { throw 'Run only on CEM-730XD.' }
Set-Location 'C:\Programs\Programming\Project\CEMWarehouseManager'
$OutputEncoding = [Text.UTF8Encoding]::new($false)
[Console]::OutputEncoding = $OutputEncoding
$mysql = 'C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe'
$dump = 'C:\Program Files\MySQL\MySQL Server 8.0\bin\mysqldump.exe'
$stamp = Get-Date -Format yyyyMMddHHmmss
$folder = Join-Path (Get-Location) ".runtime/equipment-import-$stamp"
New-Item -ItemType Directory -Path $folder | Out-Null
$acl = Get-Acl $folder
$acl.SetAccessRuleProtection($true, $false)
foreach ($rule in @($acl.Access)) { [void]$acl.RemoveAccessRuleSpecific($rule) }
foreach ($sid in @([Security.Principal.WindowsIdentity]::GetCurrent().User, [Security.Principal.SecurityIdentifier]::new('S-1-5-18'), [Security.Principal.SecurityIdentifier]::new('S-1-5-32-544'))) {
    $acl.AddAccessRule([Security.AccessControl.FileSystemAccessRule]::new($sid, 'FullControl', 'ContainerInherit,ObjectInherit', 'None', 'Allow'))
}
Set-Acl $folder $acl
$options = Join-Path $folder 'admin.cnf'
function Sql([string]$Query) {
    $lines = @($Query | & $mysql "--defaults-file=$options" --default-character-set=utf8mb4 --batch --raw --skip-column-names)
    if ($LASTEXITCODE -ne 0) { throw 'SQL failed; pending transaction rolled back on disconnect.' }
    return $lines
}
function Backup([string]$Schema, [string]$Path, [string[]]$Tables = @()) {
    & $dump "--defaults-file=$options" --single-transaction --set-gtid-purged=OFF --no-tablespaces --hex-blob --skip-comments --skip-dump-date --order-by-primary --skip-extended-insert --default-character-set=utf8mb4 "--result-file=$Path" $Schema @Tables
    if ($LASTEXITCODE -ne 0 -or (Get-Item $Path).Length -eq 0) { throw "Backup failed: $Schema" }
}
function Restore([string]$Schema, [string]$Path) {
    Sql "CREATE DATABASE $Schema CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;" | Out-Null
    $sourcePath = $Path.Replace('\','/')
    & $mysql "--defaults-file=$options" --default-character-set=utf8mb4 --database=$Schema "--execute=source $sourcePath"
    if ($LASTEXITCODE -ne 0) { throw "Restore failed: $Schema" }
}
function ImportSql([string]$Target) {
@"
USE $Target;
CREATE TEMPORARY TABLE import_guard (ok INT NOT NULL CHECK (ok=1));
START TRANSACTION;
INSERT INTO import_guard SELECT COUNT(*)=273 FROM $sourceSchema.goods;
INSERT INTO import_guard SELECT COUNT(*)=0 FROM $sourceSchema.goods g LEFT JOIN category c ON c.id=LPAD(g.goodsType,4,'0')
 WHERE CAST(g.id AS CHAR) NOT REGEXP '^[0-9]{7,8}$' OR LEFT(LPAD(g.id,8,'0'),4)<>LPAD(g.goodsType,4,'0')
 OR LEFT(LPAD(g.id,8,'0'),2)<>LPAD(g.storage,2,'0') OR c.id IS NULL OR c.warehouse_id<>LPAD(g.storage,2,'0')
 OR g.name IS NULL OR CHAR_LENGTH(TRIM(g.name))=0 OR CHAR_LENGTH(g.name)>200 OR CHAR_LENGTH(g.remark)>2000;
INSERT INTO import_guard SELECT COUNT(*)=COUNT(DISTINCT LPAD(id,8,'0')) FROM $sourceSchema.goods;
-- The previously approved reset-to-one policy applies only to this known dataset.
INSERT INTO import_guard SELECT COUNT(*)=0 FROM $sourceSchema.goods WHERE count IS NULL OR NOT (count=1 OR (count=0 AND id IN (3090501,3090511)));
INSERT INTO import_guard SELECT COUNT(*)=2 FROM $sourceSchema.goods WHERE count=0 AND id IN (3090501,3090511);
INSERT INTO import_guard SELECT COUNT(*)=0 FROM equipment WHERE id NOT IN (SELECT LPAD(id,8,'0') FROM $sourceSchema.goods);
INSERT INTO import_guard SELECT COUNT(*)=0 OR EXISTS(SELECT 1 FROM legacy_import_batch WHERE source='$sourceLabel' AND source_sha256='$sourceHash') FROM equipment;
INSERT INTO import_guard SELECT COUNT(*)=0 FROM legacy_import_batch WHERE source='$sourceLabel' AND source_sha256<>'$sourceHash';
INSERT INTO legacy_import_batch(id,source,source_sha256,policies_json,manifest_json)
 SELECT '$batchId','$sourceLabel','$sourceHash',JSON_OBJECT('scope','equipment-only','inventory','reset-one','accounts','unchanged','history','unchanged'),
 JSON_OBJECT('equipmentBefore',0,'equipmentImported',273,'backupFolder','$sqlFolder')
 WHERE NOT EXISTS(SELECT 1 FROM legacy_import_batch WHERE source='$sourceLabel');
SET @batch=(SELECT id FROM legacy_import_batch WHERE source='$sourceLabel');
INSERT INTO equipment(id,name,category_id,purchased_on,remark,archived,state,deleted)
 SELECT LPAD(g.id,8,'0'),g.name,LPAD(g.goodsType,4,'0'),NULL,g.remark,0,'AVAILABLE',0 FROM $sourceSchema.goods g
 WHERE NOT EXISTS(SELECT 1 FROM equipment e WHERE e.id=LPAD(g.id,8,'0'));
INSERT INTO legacy_entity(source,source_table,source_id,mapped_id,batch_id,raw_json)
 SELECT '$sourceLabel','goods',CAST(g.id AS CHAR),LPAD(g.id,8,'0'),@batch,
 JSON_OBJECT('id',g.id,'name',g.name,'storage',g.storage,'goodsType',g.goodsType,'count',g.count,'remark',g.remark)
 FROM $sourceSchema.goods g WHERE NOT EXISTS(SELECT 1 FROM legacy_entity l WHERE l.source='$sourceLabel' AND l.source_table='goods' AND l.source_id=CAST(g.id AS CHAR));
INSERT INTO import_guard SELECT COUNT(*)=273 FROM equipment;
INSERT INTO import_guard SELECT COUNT(*)=273 FROM legacy_entity WHERE source='$sourceLabel';
INSERT INTO import_guard SELECT COUNT(*)=0 FROM $sourceSchema.goods g LEFT JOIN equipment e ON e.id=LPAD(g.id,8,'0')
 WHERE e.id IS NULL OR NOT(BINARY e.name <=> BINARY g.name) OR NOT(BINARY e.remark <=> BINARY g.remark)
 OR e.category_id<>LPAD(g.goodsType,4,'0') OR e.purchased_on IS NOT NULL OR e.archived<>0 OR e.deleted<>0 OR e.state<>'AVAILABLE';
INSERT INTO import_guard SELECT COUNT(*)=0 FROM $sourceSchema.goods g LEFT JOIN legacy_entity l ON l.source='$sourceLabel' AND l.source_table='goods' AND l.source_id=CAST(g.id AS CHAR)
 WHERE l.id IS NULL OR l.mapped_id<>LPAD(g.id,8,'0') OR NOT(JSON_EXTRACT(l.raw_json,'$.count') <=> CAST(g.count AS JSON));
COMMIT;
SELECT 'VERIFIED',COUNT(*),SUM(state='AVAILABLE') FROM equipment;
"@
}
try {
    $secure = Read-Host 'MySQL root password' -AsSecureString
    try { $password = [Net.NetworkCredential]::new('', $secure).Password } finally { $secure.Dispose() }
    if ($password -match '[\r\n]') { throw 'Unsupported password newline.' }
    $escapedPassword = $password.Replace('\','\\').Replace('"','\"')
    [IO.File]::WriteAllText($options, "[client]`nhost=127.0.0.1`nuser=root`npassword=`"$escapedPassword`"`n", $OutputEncoding)
    $password = $null; $escapedPassword = $null
    Write-Host 'Backing up actual source and production databases...'
    Backup 'warehouse_manager' (Join-Path $folder 'source.sql')
    Backup 'warehouse_manager_v2' (Join-Path $folder 'production-before.sql')
    $sourceHash = (Get-FileHash (Join-Path $folder 'source.sql') -Algorithm SHA256).Hash.ToLowerInvariant()
    $sourceSchema = "warehouse_legacy_restore_equipment_$stamp"
    $rehearsalSchema = "warehouse_migration_rehearsal_equipment_$stamp"
    Restore $sourceSchema (Join-Path $folder 'source.sql')
    Restore $rehearsalSchema (Join-Path $folder 'production-before.sql')
    $sourceLabel = 'CEM-730XD.warehouse_manager.equipment.20261208'
    $batchId = [guid]::NewGuid().ToString()
    $sqlFolder = $folder.Replace('\','/')
    $tables = @(Sql "SELECT table_name FROM information_schema.tables WHERE table_schema='warehouse_manager_v2' AND table_type='BASE TABLE' AND table_name NOT IN ('equipment','legacy_entity','legacy_import_batch') ORDER BY table_name;")
    Backup 'warehouse_manager_v2' (Join-Path $folder 'unrelated-before.sql') $tables
    $rehearsalSql = ImportSql $rehearsalSchema
    [IO.File]::WriteAllText((Join-Path $folder 'rehearsal.sql'), $rehearsalSql, $OutputEncoding)
    Write-Host 'Rehearsal import and duplicate-run verification...'
    Sql $rehearsalSql | Tee-Object -FilePath (Join-Path $folder 'rehearsal-result.txt')
    Sql $rehearsalSql | Tee-Object -FilePath (Join-Path $folder 'idempotency-result.txt')
    Backup $rehearsalSchema (Join-Path $folder 'unrelated-rehearsal.sql') $tables
    if ((Get-FileHash (Join-Path $folder 'unrelated-before.sql')).Hash -ne (Get-FileHash (Join-Path $folder 'unrelated-rehearsal.sql')).Hash) { throw 'Rehearsal changed unrelated data.' }
    $rollback = @"
CREATE TEMPORARY TABLE rollback_guard (ok INT NOT NULL CHECK(ok=1));
START TRANSACTION;
INSERT INTO rollback_guard SELECT COUNT(*)=273 FROM equipment;
INSERT INTO rollback_guard SELECT COUNT(*)=0 FROM loan_item WHERE equipment_id IN (SELECT mapped_id FROM legacy_entity WHERE source='$sourceLabel');
DELETE e FROM equipment e JOIN legacy_entity l ON e.id=l.mapped_id WHERE l.source='$sourceLabel' AND l.source_table='goods';
DELETE FROM legacy_entity WHERE source='$sourceLabel';
DELETE FROM legacy_import_batch WHERE source='$sourceLabel';
INSERT INTO rollback_guard SELECT COUNT(*)=0 FROM equipment;
COMMIT;
"@
    [IO.File]::WriteAllText((Join-Path $folder 'rollback.sql'), "USE warehouse_manager_v2;`n$rollback", $OutputEncoding)
    Sql "USE $rehearsalSchema; $rollback" | Out-Null
    Sql $rehearsalSql | Out-Null
    Write-Host 'PASS: rehearsal, repeat import, rollback and reimport.'
    if ($Apply) {
        $productionSql = ImportSql 'warehouse_manager_v2'
        [IO.File]::WriteAllText((Join-Path $folder 'apply.sql'), $productionSql, $OutputEncoding)
        Sql $productionSql | Tee-Object -FilePath (Join-Path $folder 'production-result.txt')
        Backup 'warehouse_manager_v2' (Join-Path $folder 'unrelated-after.sql') $tables
        if ((Get-FileHash (Join-Path $folder 'unrelated-before.sql')).Hash -ne (Get-FileHash (Join-Path $folder 'unrelated-after.sql')).Hash) { throw 'Unrelated data changed during import; inspect report and do not roll back blindly.' }
        Backup 'warehouse_manager_v2' (Join-Path $folder 'production-after.sql')
        Write-Host 'PASS: 273 equipment imported; names, remarks, IDs and availability verified; accounts and history unchanged.'
    }
    @{SourceHash=$sourceHash; SourceSchema=$sourceSchema; RehearsalSchema=$rehearsalSchema; Applied=[bool]$Apply; Equipment=273; Rehearsal='passed'; Idempotency='passed'; Rollback='passed'; FinishedAt=(Get-Date).ToString('o')} | ConvertTo-Json | Set-Content (Join-Path $folder 'result.json') -Encoding UTF8
    Write-Host "Evidence and backups: $folder"
} finally {
    if (Test-Path -LiteralPath $options) { Remove-Item -LiteralPath $options -Force }
}
