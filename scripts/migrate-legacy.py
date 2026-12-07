"""Import a reviewed, restored legacy database in one transaction.

The source and destination must be on the same configured MySQL instance.
Requires PyMySQL and LEGACY_DB_HOST/PORT/USER/PASSWORD. Restore/validate the SQL
backup and apply Flyway V3 first. Run plan, rehearse apply/verify/rollback, then
apply to production with the service stopped. Never run this against old production.
Policies are explicit: this migration keeps only the existing LinXiudeng login,
and resets current unit availability to one as confirmed by the owner. Old stock
counts, account identities and every history row survive in source snapshots;
old passwords remain only in the protected original backup, never the new database.
"""
import argparse
from collections import Counter
import datetime
import decimal
import hashlib
import json
import os
from pathlib import Path
import re
import uuid

import pymysql

TABLES = ('goods', 'goodstype', 'menu', 'record', 'storage', 'user')
POLICIES = {'inventory': 'reset-one', 'accounts': 'keep-bootstrap-only'}


def encode(value):
    if isinstance(value, (datetime.datetime, datetime.date, decimal.Decimal)):
        return str(value)
    raise TypeError(type(value).__name__)


def canonical(value):
    return json.dumps(value, ensure_ascii=False, sort_keys=True, default=encode)


def digest(value):
    return hashlib.sha256(canonical(value).encode('utf-8')).hexdigest()


def identifier(value):
    if not re.fullmatch(r'[A-Za-z0-9_]+', value):
        raise ValueError('Invalid database identifier')
    return '`' + value + '`'


def equipment_id(value):
    text = str(value)
    if not re.fullmatch(r'[0-9]{7,8}', text):
        raise ValueError('Invalid legacy equipment id: ' + text)
    return text.zfill(8)


def text(value):
    return None if value is None else str(value)


def source_snapshot(table, row):
    result = dict(row)
    if table == 'user':
        result.pop('password', None)
    return result


def destination_equipment(row):
    code = equipment_id(row['id'])
    return {'id': code, 'name': row['name'], 'category_id': code[:4],
            'purchased_on': None, 'remark': row['remark'], 'archived': 0}


def destination_history(row, source):
    return {'source': source + '.record', 'source_id': str(row['id']),
            'raw_json': canonical(row), 'equipment_original': text(row['goods']),
            'equipment_mapped': equipment_id(row['goods']) if re.fullmatch(r'[0-9]{7,8}', str(row['goods'])) else None,
            'employee_original': text(row['admin_id']), 'employee_mapped': None,
            'quantity': row['count'], 'operation_time': text(row['createtime']),
            'borrower_name': row.get('applicant_name'), 'borrower_phone': row.get('user_phone'),
            'remark': row['remark']}


def mapped_id(table, row):
    if table == 'goods':
        return equipment_id(row['id'])
    if table == 'storage':
        return str(row['id']).zfill(2)
    if table == 'goodstype':
        return str(row['id']).zfill(4)
    return None


def rows(cursor, table):
    cursor.execute('SELECT * FROM ' + identifier(table) + ' ORDER BY 1')
    return cursor.fetchall()


def unaffected(cursor):
    return {table: digest(rows(cursor, table)) for table in
            ('employee', 'warehouse', 'category', 'department', 'borrower', 'loan_order', 'loan_item')}


def source_data(connection, schema):
    connection.select_db(schema)
    with connection.cursor() as cursor:
        cursor.execute('SET TRANSACTION READ ONLY')
        cursor.execute('START TRANSACTION WITH CONSISTENT SNAPSHOT')
        data = {table: rows(cursor, table) for table in TABLES}
    connection.rollback()
    return data


def validate(cursor, data):
    # Fail closed on partial/imported databases or unreviewed schema differences.
    accounts = rows(cursor, 'employee')
    if len(accounts) != 1 or accounts[0]['id'] != 'LinXiudeng' or accounts[0]['role'] != 'SUPER_ADMIN':
        raise ValueError('Target must contain only the existing LinXiudeng super-admin; no accounts are silently deleted')
    categories = {r['id']: r for r in rows(cursor, 'category')}
    warehouses = {r['id']: r for r in rows(cursor, 'warehouse')}
    for row in data['storage']:
        if mapped_id('storage', row) not in warehouses:
            raise ValueError('Missing target warehouse: ' + str(row['id']))
    for row in data['goodstype']:
        if mapped_id('goodstype', row) not in categories:
            raise ValueError('Missing target category: ' + str(row['id']))
    seen = set()
    for row in data['goods']:
        code = equipment_id(row['id'])
        if code in seen:
            raise ValueError('Equipment ids collide after normalization: ' + code)
        seen.add(code)
        if code[:4] not in categories or code[:4] != str(row['goodsType']).zfill(4) or code[:2] != str(row['storage']).zfill(2):
            raise ValueError('Invalid equipment/category/warehouse mapping: ' + code)
        if not row['name'] or len(row['name']) > 200 or len(row['remark'] or '') > 2000:
            raise ValueError('Equipment data exceeds target limits: ' + code)
    for row in data['record']:
        if len(row.get('applicant_name') or '') > 80 or len(row.get('user_phone') or '') > 32:
            raise ValueError('History data exceeds target limits: ' + str(row['id']))


def summary(data):
    employee_ids = {r['id'] for r in data['user']}
    equipment_ids = {r['id'] for r in data['goods']}
    return {
        'sourceCounts': {table: len(data[table]) for table in TABLES},
        'currentInventoryNormalized': [{'originalId': str(r['id']), 'mappedId': equipment_id(r['id']),
                                        'oldCount': r['count'], 'newCount': 1}
                                       for r in data['goods'] if r['count'] != 1],
        'oldLoginsNotCreated': len(data['user']),
        'missingOriginalEmployeeIds': sorted({r['admin_id'] for r in data['record'] if r['admin_id'] is not None and r['admin_id'] not in employee_ids}),
        'missingOriginalEquipmentIds': sorted({r['goods'] for r in data['record'] if r['goods'] not in equipment_ids}),
        'historyQuantityCounts': dict(Counter(str(r['count']) for r in data['record'])),
    }


def check_equal(actual, expected, label):
    for key, value in expected.items():
        if key == 'raw_json':
            equal = json.loads(actual[key]) == json.loads(value)
        elif key == 'quantity':
            equal = actual[key] is None if value is None else actual[key] == decimal.Decimal(value)
        else:
            equal = actual[key] == value
        if not equal:
            raise ValueError('Reconciliation mismatch: ' + label + '.' + key)


def verify(cursor, data, batch, source):
    manifest = json.loads(batch['manifest_json'])
    if unaffected(cursor) != manifest['unaffected']:
        raise ValueError('Unrelated business data changed; review before retry or rollback')
    cursor.execute('SELECT COUNT(*) AS total FROM equipment')
    if cursor.fetchone()['total'] != manifest['equipmentBefore'] + len(data['goods']):
        raise ValueError('Equipment count mismatch')
    for row in data['goods']:
        expected = destination_equipment(row)
        cursor.execute('SELECT * FROM equipment WHERE id=%s', (expected['id'],))
        actual = cursor.fetchone()
        if actual is None:
            raise ValueError('Missing migrated equipment: ' + expected['id'])
        check_equal(actual, expected, 'equipment.' + expected['id'])
    cursor.execute('SELECT * FROM legacy_record WHERE source=%s ORDER BY source_id', (source + '.record',))
    records = {r['source_id']: r for r in cursor.fetchall()}
    if len(records) != len(data['record']):
        raise ValueError('History count mismatch')
    for row in data['record']:
        expected = destination_history(row, source)
        if expected['source_id'] not in records:
            raise ValueError('Missing historical source id: ' + expected['source_id'])
        check_equal(records[expected['source_id']], {**expected, 'batch_id': batch['id']}, 'history.' + expected['source_id'])
    cursor.execute('SELECT * FROM legacy_entity WHERE source=%s', (source,))
    entities = {(r['source_table'], r['source_id']): r for r in cursor.fetchall()}
    if len(entities) != sum(len(data[t]) for t in TABLES if t != 'record'):
        raise ValueError('Source snapshot count mismatch')
    for table in TABLES:
        if table == 'record':
            continue
        for row in data[table]:
            key = (table, str(row['id']))
            if key not in entities:
                raise ValueError('Missing source snapshot: ' + str(key))
            check_equal(entities[key], {'raw_json': canonical(source_snapshot(table, row)),
                                        'mapped_id': mapped_id(table, row), 'batch_id': batch['id']}, 'snapshot.' + str(key))
    return {'equipment': len(data['goods']), 'history': len(records), 'sourceSnapshots': len(entities),
            'employees': 1, 'unrelatedBusinessDataUnchanged': True}


def insert(cursor, table, values):
    columns = ','.join(identifier(k) for k in values)
    cursor.execute('INSERT INTO ' + identifier(table) + ' (' + columns + ') VALUES (' + ','.join(['%s'] * len(values)) + ')', tuple(values.values()))


def migrate(connection, args, data, source_sha):
    connection.select_db(args.target_schema)
    lock = 'legacy_import_' + args.target_schema
    with connection.cursor() as cursor:
        cursor.execute('SELECT GET_LOCK(%s,10) AS acquired', (lock,))
        if cursor.fetchone()['acquired'] != 1:
            raise ValueError('Another migration is running')
    try:
        connection.begin()
        with connection.cursor() as cursor:
            validate(cursor, data)
            cursor.execute('SELECT * FROM legacy_import_batch WHERE source=%s FOR UPDATE', (args.source,))
            batch = cursor.fetchone()
            result = {**summary(data), 'target': args.target_schema, 'sourceSha256': source_sha,
                      'policies': POLICIES, 'action': args.action}
            if batch:
                if json.loads(batch['manifest_json']).get('recordsClearedAt'):
                    raise ValueError('These loan records were explicitly cleared by the owner; legacy reimport/rollback is retired')
                if batch['source_sha256'] != source_sha or json.loads(batch['policies_json']) != POLICIES:
                    raise ValueError('Source dump/policies changed; refusing to overwrite a prior import')
                result.update({'batchId': batch['id'], 'verified': verify(cursor, data, batch, args.source)})
                if args.action == 'rollback':
                    cursor.execute('DELETE FROM legacy_record WHERE batch_id=%s', (batch['id'],))
                    for row in data['goods']:
                        cursor.execute('DELETE FROM equipment WHERE id=%s', (equipment_id(row['id']),))
                    cursor.execute('DELETE FROM legacy_entity WHERE batch_id=%s', (batch['id'],))
                    cursor.execute('DELETE FROM legacy_import_batch WHERE id=%s', (batch['id'],))
                    cursor.execute('SELECT COUNT(*) AS total FROM equipment')
                    if cursor.fetchone()['total'] != json.loads(batch['manifest_json'])['equipmentBefore']:
                        raise ValueError('Rollback count mismatch')
                    result['rolledBack'] = True
                else:
                    result.update({'inserted': 0, 'skipped': sum(len(data[t]) for t in TABLES)})
            elif args.action in ('verify', 'rollback'):
                raise ValueError('No matching migration batch exists')
            else:
                cursor.execute('SELECT id FROM equipment')
                existing = {r['id'] for r in cursor.fetchall()}
                if existing.intersection(equipment_id(r['id']) for r in data['goods']):
                    raise ValueError('Untracked equipment overlap; refusing to overwrite')
                cursor.execute('SELECT COUNT(*) AS total FROM legacy_record WHERE source=%s', (args.source + '.record',))
                if cursor.fetchone()['total']:
                    raise ValueError('Untracked historical source already exists')
                if args.action == 'apply':
                    batch_id = str(uuid.uuid4())
                    manifest = {'unaffected': unaffected(cursor), 'equipmentBefore': len(existing), 'sourceCounts': result['sourceCounts']}
                    batch = {'id': batch_id, 'source': args.source, 'source_sha256': source_sha,
                             'policies_json': canonical(POLICIES), 'manifest_json': canonical(manifest)}
                    insert(cursor, 'legacy_import_batch', batch)
                    for row in data['goods']:
                        insert(cursor, 'equipment', destination_equipment(row))
                    for row in data['record']:
                        insert(cursor, 'legacy_record', {**destination_history(row, args.source), 'batch_id': batch_id})
                    for table in TABLES:
                        if table == 'record':
                            continue
                        for row in data[table]:
                            insert(cursor, 'legacy_entity', {'source': args.source, 'source_table': table,
                                   'source_id': str(row['id']), 'mapped_id': mapped_id(table, row),
                                   'batch_id': batch_id, 'raw_json': canonical(source_snapshot(table, row))})
                    result.update({'batchId': batch_id, 'verified': verify(cursor, data, batch, args.source),
                                   'inserted': sum(len(data[t]) for t in TABLES), 'skipped': 0})
            if args.action in ('apply', 'rollback'):
                connection.commit()
            else:
                connection.rollback()
            return result
    except Exception:
        connection.rollback()
        raise
    finally:
        with connection.cursor() as cursor:
            cursor.execute('SELECT RELEASE_LOCK(%s)', (lock,))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--source-schema', required=True)
    parser.add_argument('--target-schema', required=True)
    parser.add_argument('--source', default='warehouse_manager')
    parser.add_argument('--source-file', required=True)
    parser.add_argument('--report', required=True)
    parser.add_argument('--action', choices=('plan', 'apply', 'verify', 'rollback'), default='plan')
    parser.add_argument('--inventory-policy', choices=('reset-one',), required=True)
    parser.add_argument('--account-policy', choices=('keep-bootstrap-only',), required=True)
    args = parser.parse_args()
    identifier(args.source_schema)
    identifier(args.target_schema)
    if not args.source_schema.startswith('warehouse_legacy_restore_') or args.source_schema == args.target_schema:
        raise ValueError('Source must be an isolated restored copy')
    if args.target_schema != 'warehouse_manager_v2' and not args.target_schema.startswith('warehouse_migration_rehearsal_'):
        raise ValueError('Target is not a designated migration database')
    report_path = Path(args.report)
    if report_path.exists():
        raise ValueError('Use a new report path to retain prior migration evidence')
    source_file = Path(args.source_file)
    source_sha = hashlib.sha256(source_file.read_bytes()).hexdigest()
    connection = pymysql.connect(host=os.environ['LEGACY_DB_HOST'], port=int(os.getenv('LEGACY_DB_PORT', '3306')),
                                 user=os.environ['LEGACY_DB_USER'], password=os.environ['LEGACY_DB_PASSWORD'],
                                 charset='utf8mb4', cursorclass=pymysql.cursors.DictCursor, connect_timeout=10)
    try:
        data = source_data(connection, args.source_schema)
        sql = source_file.read_text('utf-8-sig')
        for table in TABLES:
            if len(data[table]) != len(re.findall(r'^INSERT INTO `' + table + r'` VALUES', sql, re.M)):
                raise ValueError('Restored row count differs from supplied dump: ' + table)
        result = migrate(connection, args, data, source_sha)
        report_path.parent.mkdir(parents=True, exist_ok=True)
        report_path.write_text(json.dumps(result, ensure_ascii=False, indent=2), encoding='utf-8')
        print(json.dumps(result, ensure_ascii=False, indent=2))
    finally:
        connection.close()


if __name__ == '__main__':
    main()
