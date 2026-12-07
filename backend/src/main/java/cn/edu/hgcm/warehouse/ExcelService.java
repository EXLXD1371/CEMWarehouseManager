package cn.edu.hgcm.warehouse;

import static cn.edu.hgcm.warehouse.Dto.*;
import static cn.edu.hgcm.warehouse.Rules.*;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Service
class ExcelService {
    private final CoreService core;
    ExcelService(CoreService core) { this.core = core; }

    @Transactional
    public byte[] template() throws IOException {
        core.requireManager();
        try (Workbook workbook = new XSSFWorkbook(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet("设备导入");
            Row header = sheet.createRow(0);
            String[] columns = {"编号", "名称", "购买时间", "备注"};
            for (int i = 0; i < columns.length; i++) {
                header.createCell(i).setCellValue(columns[i]);
                sheet.setColumnWidth(i, (i == 1 || i == 3 ? 48 : 22) * 256);
            }
            CellStyle text = workbook.createCellStyle();
            text.setDataFormat(workbook.createDataFormat().getFormat("@"));
            sheet.setDefaultColumnStyle(0, text);
            sheet.createFreezePane(0, 1);
            Sheet instructions = workbook.createSheet("填写说明");
            instructions.createRow(0).createCell(0).setCellValue("在设备导入页填写；编号为八位文本，数量固定为1；购买时间可空或 YYYY-MM-DD；不允许重复编号。示例仅在本说明页。");
            instructions.createRow(1).createCell(0).setCellValue("01010101 | 示例设备 | 2026-01-01 | 备注原样保留");
            workbook.write(output);
            return output.toByteArray();
        }
    }

    @Transactional
    public int importEquipment(MultipartFile file) throws IOException {
        core.requireManager();
        List<EquipmentInput> inputs = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        HashSet<String> seen = new HashSet<>();
        try (Workbook workbook = WorkbookFactory.create(file.getInputStream())) {
            Sheet sheet = workbook.getSheetAt(0);
            if (sheet.getLastRowNum() > 5000) throw bad("每次最多导入 5000 行");
            DataFormatter formatter = new DataFormatter();
            String[] expected = {"编号", "名称", "购买时间", "备注"};
            Row header = sheet.getRow(0);
            if (header == null) throw bad("缺少表头");
            for (int i = 0; i < 4; i++) {
                if (!expected[i].equals(formatter.formatCellValue(header.getCell(i)).strip())) throw bad("请使用系统提供的导入模板");
            }
            for (int rowNumber = 1; rowNumber <= sheet.getLastRowNum(); rowNumber++) {
                Row row = sheet.getRow(rowNumber);
                if (row == null) continue;
                String id = formatter.formatCellValue(row.getCell(0)).strip();
                String name = formatter.formatCellValue(row.getCell(1)).strip();
                String dateText = formatter.formatCellValue(row.getCell(2)).strip();
                String remark = formatter.formatCellValue(row.getCell(3));
                if ((id + name + dateText + remark).isBlank()) continue;
                try {
                    for (int i = 0; i < 4; i++) {
                        if (row.getCell(i) != null && row.getCell(i).getCellType() == CellType.FORMULA) throw bad("不接受公式，请粘贴为值");
                    }
                    if (!id.matches("[0-9]{8}")) throw bad("编号必须为八位文本，包含前导零");
                    if (name.isBlank() || name.length() > 200 || remark.length() > 2000) throw bad("名称为空或字段过长");
                    if (!seen.add(id) || core.equipments.existsById(id)) throw bad("设备编号重复：" + id);
                    if (!core.categories.existsById(id.substring(0, 4))) throw bad("仓库或分类不存在：" + id);
                    LocalDate date = null;
                    Cell cell = row.getCell(2);
                    if (!dateText.isEmpty()) {
                        date = cell.getCellType() == CellType.NUMERIC && DateUtil.isCellDateFormatted(cell)
                                ? cell.getLocalDateTimeCellValue().toLocalDate() : LocalDate.parse(dateText);
                    }
                    inputs.add(new EquipmentInput(id, name, id.substring(0, 4), date, remark));
                } catch (RuntimeException exception) {
                    errors.add("第 " + (rowNumber + 1) + " 行：" + exception.getMessage());
                }
            }
        } catch (org.apache.poi.EmptyFileException exception) {
            throw bad("文件为空");
        }
        if (!errors.isEmpty()) throw bad(String.join("\n", errors));
        if (inputs.isEmpty()) throw bad("文件没有设备数据");
        for (EquipmentInput input : inputs) core.saveEquipment(input, true);
        return inputs.size();
    }
}
