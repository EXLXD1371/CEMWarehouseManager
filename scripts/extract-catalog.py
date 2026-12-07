"""Read the repository's asset workbook without modifying it; emit reviewable catalog SQL."""
import json
import pathlib
import re
import xml.etree.ElementTree as ET
import zipfile

ROOT = pathlib.Path(__file__).resolve().parents[1]
NS = {"m": "http://schemas.openxmlformats.org/spreadsheetml/2006/main"}


def extract(path):
    with zipfile.ZipFile(path) as archive:
        strings = ["".join(x.itertext()) for x in ET.fromstring(archive.read("xl/sharedStrings.xml")).findall("m:si", NS)]
        sheet = ET.fromstring(archive.read("xl/worksheets/sheet1.xml"))
    warehouses, categories, assets, anomalies = [], [], [], []
    warehouse = category = None
    for row in sheet.findall("m:sheetData/m:row", NS):
        cells = {}
        for cell in row:
            value = cell.findtext("m:v", "", NS)
            if cell.get("t") == "s":
                value = strings[int(value)]
            cells[re.sub(r"\d", "", cell.get("r"))] = value
        if re.match(r"^\d{2}\D", cells.get("E", "")):
            warehouse = {"id": cells["E"][:2], "name": cells["E"][2:]}
            warehouses.append(warehouse)
        if re.match(r"^\d{2}\D", cells.get("F", "")) and warehouse:
            category = {"id": warehouse["id"] + cells["F"][:2], "warehouse_id": warehouse["id"], "name": cells["F"][2:], "hints": []}
            categories.append(category)
        if cells.get("G") and category:
            category["hints"].append(cells["G"])
        code, name = cells.get("A", ""), cells.get("B", "")
        if int(row.get("r")) > 3 and (code or name):
            if re.fullmatch(r"\d{7,8}", code) and name:
                assets.append({"id": code.zfill(8), "name": name, "remark": cells.get("C") or None})
            else:
                anomalies.append({"row": row.get("r"), "id": code, "name": name})
    return warehouses, categories, assets, anomalies


if __name__ == "__main__":
    warehouses, categories, assets, anomalies = extract(next((ROOT / "docs").glob("*.xlsx")))
    def sql(value):
        return "'" + value.replace("'", "''") + "'"
    lines = ["-- Extracted from docs asset workbook, columns E/F/G. No inventory is seeded."]
    for item in warehouses:
        lines.append(f"INSERT INTO warehouse VALUES ({sql(item['id'])}, {sql(item['name'])});")
    for item in categories:
        hint = "；".join(item["hints"]) + "。后四位按小类/型号与顺序号手工填写，避免重复。"
        lines.append("INSERT INTO category VALUES (" + ", ".join(sql(v) for v in [item["id"], item["warehouse_id"], item["name"], hint]) + ");")
    target = ROOT / "backend/src/main/resources/db/migration/V2__asset_catalog.sql"
    target.write_text("\n".join(lines) + "\n", encoding="utf-8")
    output = ROOT / ".runtime"
    output.mkdir(exist_ok=True)
    (output / "asset-source-review.json").write_text(json.dumps({"assets": assets, "anomalies": anomalies}, ensure_ascii=False, indent=2), encoding="utf-8")
    print(json.dumps({"warehouses": warehouses, "categories": len(categories), "assets": len(assets), "anomalies": anomalies}, ensure_ascii=False))
