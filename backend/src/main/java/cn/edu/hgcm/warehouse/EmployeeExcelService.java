package cn.edu.hgcm.warehouse;

import static cn.edu.hgcm.warehouse.Rules.*;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.*;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddressList;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional(rollbackFor = Exception.class)
class EmployeeExcelService {
    private static final int MAX_ROWS = 500;
    private static final String[] HEADERS = {"学号", "姓名", "联系电话", "角色", "是否有借出权限"};
    private final CoreService core;
    private final Employees employees;

    EmployeeExcelService(CoreService core, Employees employees) { this.core = core; this.employees = employees; }

    private Workbook readWorkbook(MultipartFile file) {
        try (var input = file.getInputStream()) {
            return WorkbookFactory.create(input);
        } catch (IOException | RuntimeException exception) {
            throw bad("无法读取 Excel，请上传未加密且未损坏的 .xlsx 或 .xls 文件");
        }
    }

    public byte[] template() throws IOException {
        Employee actor = core.requireManager();
        try (Workbook workbook = new XSSFWorkbook(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet("员工导入");
            CellStyle text = workbook.createCellStyle();
            text.setDataFormat(workbook.createDataFormat().getFormat("@"));
            CellStyle heading = workbook.createCellStyle();
            Font font = workbook.createFont(); font.setBold(true); font.setColor(IndexedColors.WHITE.getIndex());
            heading.setFont(font);
            heading.setFillForegroundColor(IndexedColors.DARK_TEAL.getIndex());
            heading.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            Row header = sheet.createRow(0); header.setHeightInPoints(26);
            for (int i = 0; i < HEADERS.length; i++) {
                Cell cell = header.createCell(i); cell.setCellValue(HEADERS[i]); cell.setCellStyle(heading);
                sheet.setColumnWidth(i, 24 * 256); sheet.setDefaultColumnStyle(i, text);
            }
            sheet.createFreezePane(0, 1);
            dropdown(sheet, 3, "SUPER_ADMIN".equals(actor.role) ? new String[]{"普通员工", "管理员"} : new String[]{"普通员工"});
            dropdown(sheet, 4, new String[]{"是", "否"});
            Sheet instructions = workbook.createSheet("填写说明");
            String[] notes = {
                "请在员工导入页填写五列，全部必填；最多 500 名员工，空白行忽略。示例仅在本说明页。",
                "学号和联系电话必须为文本，保留前导零；已被 Excel 截断的数字不能自动恢复，请对照原始资料重新填写。",
                "角色填写普通员工或管理员；管理员只能导入普通员工，超管可导入管理员；不允许导入超级管理员。",
                "是否有借出权限填写是或否，控制普通员工的借出及归还权限；管理员默认拥有借还权限，不受此列的否影响。",
                "仅新增账号；已有或已删除账号、重复电话、学号与他人电话冲突均拒绝。整批校验失败时不导入任何员工。",
                "上传时在页面设置本批员工的初始密码（至少 10 个字符，UTF-8 不超过 72 字节）；密码不写入 Excel。新账号默认启用。",
                "示例：001234 | 示例员工 | 013800000000 | 普通员工 | 否"
            };
            instructions.setColumnWidth(0, 120 * 256);
            CellStyle wrap = workbook.createCellStyle(); wrap.setWrapText(true);
            for (int i = 0; i < notes.length; i++) {
                Row row = instructions.createRow(i); row.setHeightInPoints(42);
                Cell cell = row.createCell(0); cell.setCellValue(notes[i]); cell.setCellStyle(wrap);
            }
            workbook.write(output); return output.toByteArray();
        }
    }

    private void dropdown(Sheet sheet, int column, String[] values) {
        DataValidationHelper helper = sheet.getDataValidationHelper();
        DataValidation validation = helper.createValidation(helper.createExplicitListConstraint(values),
                new CellRangeAddressList(1, MAX_ROWS, column, column));
        validation.setEmptyCellAllowed(false); validation.setShowErrorBox(true);
        validation.createErrorBox("填写错误", "请从下拉列表选择");
        sheet.addValidationData(validation);
    }

    public int importEmployees(MultipartFile file, String initialPassword) throws IOException {
        Employee actor = core.requireManager();
        core.validatePassword(initialPassword);
        List<Dto.EmployeeInput> inputs = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        Map<String, Integer> identities = new HashMap<>();
        if (file.isEmpty()) throw bad("文件为空");
        try (Workbook workbook = readWorkbook(file)) {
            if (workbook.getNumberOfSheets() == 0) throw bad("缺少员工导入工作表");
            Sheet sheet = workbook.getSheetAt(0);
            if (sheet.getLastRowNum() > MAX_ROWS) throw bad("每次最多导入 500 行");
            DataFormatter formatter = new DataFormatter();
            Row header = sheet.getRow(0);
            for (int i = 0; i < HEADERS.length; i++) {
                if (header == null || !HEADERS[i].equals(formatter.formatCellValue(header.getCell(i)).strip()))
                    throw bad("请使用系统提供的员工导入模板，保持五列表头不变");
            }
            for (int index = 1; index <= sheet.getLastRowNum(); index++) {
                Row row = sheet.getRow(index);
                if (row == null) continue;
                String[] values = new String[HEADERS.length];
                for (int i = 0; i < values.length; i++) values[i] = formatter.formatCellValue(row.getCell(i)).strip();
                if (Arrays.stream(values).allMatch(String::isEmpty)) continue;
                try {
                    for (int i = 0; i < values.length; i++) {
                        Cell cell = row.getCell(i);
                        if (cell != null && (cell.getCellType() == CellType.FORMULA || cell.getCellType() == CellType.ERROR))
                            throw bad("不接受公式或错误单元格，请粘贴为值");
                        if (values[i].isEmpty()) throw bad(HEADERS[i] + "不能为空");
                    }
                    if (row.getCell(0).getCellType() != CellType.STRING || row.getCell(2).getCellType() != CellType.STRING)
                        throw bad("学号和联系电话必须按文本填写，以免丢失前导零或精度");
                    if (values[0].length() > 32 || values[1].length() > 80 || values[2].length() > 32) throw bad("学号或电话超过32字符，或姓名超过80字符");
                    String role = switch (values[3]) {
                        case "普通员工", "普通用户", "USER" -> "USER";
                        case "管理员", "ADMIN" -> "ADMIN";
                        default -> throw bad("角色只能为普通员工或管理员");
                    };
                    if (!"SUPER_ADMIN".equals(actor.role) && !"USER".equals(role)) throw bad("管理员只能导入普通员工");
                    boolean canOperate = switch (values[4]) {
                        case "是", "1" -> true;
                        case "否", "0" -> false;
                        default -> throw bad("是否有借出权限只能填写是或否");
                    };
                    for (String identity : new HashSet<>(List.of(values[0], values[2]))) {
                        Integer previous = identities.putIfAbsent(identity, index + 1);
                        if (previous != null) throw bad("学号或电话与第 " + previous + " 行重复或交叉冲突");
                        if (employees.existsById(identity) || employees.findByPhone(identity).isPresent())
                            throw bad("学号或电话已被占用（包括已删除员工）：" + identity);
                    }
                    inputs.add(new Dto.EmployeeInput(values[0], values[1], values[2], initialPassword, role, canOperate, true));
                } catch (ResponseStatusException exception) {
                    errors.add("第 " + (index + 1) + " 行：" + exception.getReason());
                }
            }
        }
        if (!errors.isEmpty()) throw bad(String.join("\n", errors));
        if (inputs.isEmpty()) throw bad("文件没有员工数据");
        for (Dto.EmployeeInput input : inputs) core.saveEmployee(input, true);
        employees.flush();
        return inputs.size();
    }
}
