"""Export actual old record rows through a read-only MySQL connection; never infer return pairs.

Requires PyMySQL (scripts/requirements.txt). Set LEGACY_DB_HOST/PORT/NAME/USER/PASSWORD.
Use a restored copy, then inspect output and reconciliation before importing via the super-admin UI.
"""
import argparse
import datetime
import decimal
import hashlib
import json
import os
import pathlib
import re


def serializable(value):
    if isinstance(value, (datetime.datetime, datetime.date, datetime.time, decimal.Decimal)):
        return str(value)
    if isinstance(value, bytes):
        return {"encoding": "hex", "value": value.hex()}
    raise TypeError(type(value).__name__)


def transform(row, employee_map):
    # The old userid is not reliably the borrower. Never resolve it to a name automatically.
    if row.get("id") is None:
        raise ValueError("record has no original primary key")
    text = lambda value: None if value is None else str(value)
    admin = row.get("admin_id", row.get("adminId"))
    return {
        "sourceId": str(row["id"]), "raw": row,
        "equipmentOriginal": text(row.get("goods")), "employeeOriginal": text(admin),
        "employeeMapped": employee_map.get(str(admin)) if admin is not None else None,
        "quantity": text(row.get("count")), "operationTime": text(row.get("createtime")),
        "borrowerName": row.get("applicant_name", row.get("applicantName")),
        "borrowerPhone": row.get("user_phone", row.get("userPhone")), "remark": row.get("remark"),
    }


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--source", required=True, help="Stable original database identity, e.g. actual-warehouse.record")
    parser.add_argument("--output", required=True)
    parser.add_argument("--employee-map", help="Reviewed JSON mapping old employee primary key to new account id")
    args = parser.parse_args()
    import pymysql
    destination = pathlib.Path(args.output).resolve()
    if destination.exists():
        raise SystemExit("Output already exists; choose a new export directory")
    mapping = json.loads(pathlib.Path(args.employee_map).read_text(encoding="utf-8-sig")) if args.employee_map else {}
    connection = pymysql.connect(host=os.getenv("LEGACY_DB_HOST", "127.0.0.1"), port=int(os.getenv("LEGACY_DB_PORT", "3306")),
                                 user=os.environ["LEGACY_DB_USER"], password=os.environ["LEGACY_DB_PASSWORD"],
                                 database=os.environ["LEGACY_DB_NAME"], charset="utf8mb4", cursorclass=pymysql.cursors.DictCursor)
    try:
        with connection.cursor() as cursor:
            cursor.execute("SET TRANSACTION READ ONLY")
            cursor.execute("START TRANSACTION WITH CONSISTENT SNAPSHOT")
            cursor.execute("SELECT COUNT(*) AS total FROM `record`")
            expected = cursor.fetchone()["total"]
            cursor.execute("SELECT * FROM `record` ORDER BY `id`")
            rows = cursor.fetchall()
        connection.rollback()
    finally:
        connection.close()
    if expected != len(rows):
        raise SystemExit("Source count mismatch; export aborted")
    output = [transform(row, mapping) for row in rows]
    destination.mkdir(parents=True)
    files = []
    for start in range(0, len(output), 1000):
        path = destination / f"records-{start // 1000 + 1:04d}.json"
        content = json.dumps({"source": args.source, "records": output[start:start + 1000]}, ensure_ascii=False, default=serializable, indent=2)
        path.write_text(content, encoding="utf-8")
        files.append({"file": path.name, "records": len(output[start:start + 1000]), "sha256": hashlib.sha256(content.encode()).hexdigest()})
    anomalies = [{"sourceId": r["sourceId"], "equipmentOriginal": r["equipmentOriginal"]} for r in output
                 if r["equipmentOriginal"] is not None and not re.fullmatch(r"[0-9]{7,8}", r["equipmentOriginal"])]
    report = {"source": args.source, "sourceCount": expected, "exportedCount": len(output), "files": files, "invalidEquipmentIds": anomalies}
    (destination / "reconciliation.json").write_text(json.dumps(report, ensure_ascii=False, indent=2), encoding="utf-8")
    print(f"Exported {len(output)} records in {len(files)} files; {len(anomalies)} equipment id anomalies. No database writes.")


if __name__ == "__main__":
    main()
