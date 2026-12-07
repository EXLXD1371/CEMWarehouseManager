"""Clear legacy and new loan records after explicit owner authorization.

Stop the application before running. Equipment, employee accounts, catalog and
non-loan source snapshots are retained byte-for-byte. A complete SQL backup is
mandatory and written before the transaction. Source/rehearsal databases are
never inferred. Requires LEGACY_DB_HOST/PORT/USER/PASSWORD and PyMySQL.
"""
import argparse
import datetime
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import uuid

import pymysql

RECORD_TABLES = ('loan_item', 'loan_order', 'legacy_record', 'borrower')
RETAINED_TABLES = ('equipment', 'employee', 'warehouse', 'category', 'department', 'legacy_entity')


def content_hash(value):
    return hashlib.sha256(json.dumps(value, ensure_ascii=False, sort_keys=True, default=str).encode()).hexdigest()


def inspect(cursor):
    counts, hashes = {}, {}
    for table in (*RECORD_TABLES, *RETAINED_TABLES):
        cursor.execute(f'SELECT * FROM `{table}` ORDER BY 1')
        values = cursor.fetchall()
        counts[table] = len(values)
        if table in RETAINED_TABLES:
            hashes[table] = content_hash(values)
    return counts, hashes


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--database', required=True)
    parser.add_argument('--output', required=True, help='New private backup/report directory')
    parser.add_argument('--confirm-clear-loan-records', action='store_true', required=True)
    args = parser.parse_args()
    if not re.fullmatch(r'warehouse_manager_v2|warehouse_migration_rehearsal_[0-9_]+', args.database):
        raise ValueError('Only the designated application or rehearsal database may be cleared')
    output = Path(args.output).resolve()
    output.mkdir(parents=True, exist_ok=False)
    params = dict(host=os.environ['LEGACY_DB_HOST'], port=int(os.getenv('LEGACY_DB_PORT', '3306')),
                  user=os.environ['LEGACY_DB_USER'], password=os.environ['LEGACY_DB_PASSWORD'],
                  charset='utf8mb4', cursorclass=pymysql.cursors.DictCursor, database=args.database)
    connection = pymysql.connect(**params)
    try:
        backup = output / 'before-clear.sql'
        completed = subprocess.run([shutil.which('mysqldump') or 'mysqldump', '--host=' + params['host'],
            '--port=' + str(params['port']), '--user=' + params['user'], '--single-transaction',
            '--routines', '--triggers', '--events', '--set-gtid-purged=OFF', '--no-tablespaces',
            '--result-file=' + str(backup), args.database],
            env={**os.environ, 'MYSQL_PWD': params['password']}, capture_output=True)
        if completed.returncode != 0 or not backup.is_file() or backup.stat().st_size == 0:
            raise RuntimeError('Database backup failed; no records deleted')
        connection.begin()
        with connection.cursor() as cursor:
            before, preserved = inspect(cursor)
            deleted = {}
            for table in RECORD_TABLES:
                cursor.execute(f'DELETE FROM `{table}`')
                deleted[table] = cursor.rowcount
            reset_id = str(uuid.uuid4())
            reset_time = datetime.datetime.now().isoformat(timespec='seconds')
            cursor.execute('SELECT id, manifest_json FROM legacy_import_batch FOR UPDATE')
            for batch in cursor.fetchall():
                manifest = json.loads(batch['manifest_json'])
                manifest['recordsClearedAt'] = reset_time
                manifest['recordResetId'] = reset_id
                cursor.execute('UPDATE legacy_import_batch SET manifest_json=%s WHERE id=%s',
                               (json.dumps(manifest, ensure_ascii=False), batch['id']))
            after, current = inspect(cursor)
            if any(after[table] != 0 for table in RECORD_TABLES) or current != preserved:
                raise RuntimeError('Reconciliation failed; transaction rolled back')
            report = {'resetId': reset_id, 'database': args.database, 'clearedAt': reset_time,
                      'backup': str(backup), 'backupSha256': hashlib.sha256(backup.read_bytes()).hexdigest(),
                      'before': before, 'deleted': deleted, 'after': after,
                      'retainedDataUnchanged': True, 'retainedHashes': preserved}
        connection.commit()
        (output / 'report.json').write_text(json.dumps(report, ensure_ascii=False, indent=2), encoding='utf-8')
        print(json.dumps(report, ensure_ascii=False, indent=2))
    except Exception:
        connection.rollback()
        raise
    finally:
        connection.close()


if __name__ == '__main__':
    main()
