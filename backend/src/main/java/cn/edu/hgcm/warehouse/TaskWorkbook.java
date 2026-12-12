package cn.edu.hgcm.warehouse;

import static cn.edu.hgcm.warehouse.TaskService.*;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

final class TaskWorkbook {
    private final Sheet sheet;
    private final CellStyle heading;
    private final CellStyle body;
    private static final int[] WIDTHS = {10, 19, 25, 30, 18, 16};

    static byte[] export(View task, boolean includeAssets) throws IOException {
        try (var book = new XSSFWorkbook(); var out = new ByteArrayOutputStream()) {
            new TaskWorkbook(book).write(task, includeAssets);
            book.write(out);
            return out.toByteArray();
        }
    }

    private TaskWorkbook(Workbook book) {
        sheet = book.createSheet("任务领用");
        for (int i = 0; i < WIDTHS.length; i++) sheet.setColumnWidth(i, WIDTHS[i] * 256);
        sheet.setFitToPage(true);
        sheet.setHorizontallyCenter(true);
        PrintSetup print = sheet.getPrintSetup();
        print.setPaperSize(PrintSetup.A4_PAPERSIZE);
        print.setFitWidth((short) 1);
        print.setFitHeight((short) 0);
        body = book.createCellStyle();
        body.setWrapText(true);
        body.setVerticalAlignment(VerticalAlignment.CENTER);
        body.setBorderBottom(BorderStyle.THIN);
        body.setBorderRight(BorderStyle.THIN);
        heading = book.createCellStyle();
        heading.cloneStyleFrom(body);
        heading.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
        heading.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        Font font = book.createFont();
        font.setBold(true);
        heading.setFont(font);
    }

    private void write(View task, boolean includeAssets) {
        Activity a = task.details().activity();
        List<Asset> assets = task.details().assets();
        Map<String, String> devices = new HashMap<>();
        for (Asset asset : assets) devices.put(asset.id(), asset.name() + " (" + asset.id() + ")");
        row(heading, "任务领用单 #" + task.id() + "  ·  " + a.title() + (task.completed() ? "  已完成" : "  未完成"));
        row(body, a.level() + "  /  " + a.groups().stream().map(Group::kind).collect(Collectors.joining("、")));
        row(body, a.startsAt().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")) + "    " + a.location());
        row(body, "负责人    " + a.leader().name() + "    " + a.leader().phone());
        for (Person person : a.participants()) row(body, "参与人员    " + person.name() + "    " + person.phone());
        for (Group group : a.groups()) {
            Live live = group.live();
            String note = live == null ? "时效  " + group.deadline() :
                    "游机 " + live.roaming() + "  /  固定 " + live.fixed() + "  /  特种摄影  " + live.special();
            row(heading, group.kind() + "机位安排    " + note);
            row(heading, "序号", "机位名称", "机位任务", "机位设备", "机位存储", "机位负责人");
            int number = 0;
            for (Position position : group.positions()) {
                String equipment = position.equipmentIds().stream().map(devices::get).collect(Collectors.joining("\n"));
                row(body, String.valueOf(++number), position.name(), position.duty(), equipment, position.storage(), position.owner());
            }
        }
        if (includeAssets) {
            row(heading, "设备清单    共 " + assets.size() + " 件");
            row(heading, "设备编号", "设备名称", "数量", "备注");
            for (Asset asset : assets) row(body, asset.id(), asset.name(), "1", Objects.toString(asset.remark(), ""));
        }
    }

    private void row(CellStyle style, String... values) {
        // Keep the same six-column print grid for headings, camera positions and the checklist.
        int[] spans = switch (values.length) {
            case 1 -> new int[]{6};
            case 4 -> new int[]{2, 1, 1, 2};
            default -> new int[]{1, 1, 1, 1, 1, 1};
        };
        int index = sheet.getPhysicalNumberOfRows();
        Row row = sheet.createRow(index);
        int col = 0, lines = 1;
        for (int i = 0; i < values.length; i++) {
            int end = col + spans[i];
            int width = 0;
            for (int j = col; j < end; j++) {
                row.createCell(j).setCellStyle(style);
                width += WIDTHS[j];
            }
            if (end > col + 1) sheet.addMergedRegion(new CellRangeAddress(index, index, col, end - 1));
            row.getCell(col).setCellValue(values[i]);
            int height = 0;
            for (String part : values[i].split("\n")) height += 1 + part.length() * 2 / (width - 2);
            lines = Math.max(lines, height);
            col = end;
        }
        row.setHeightInPoints(Math.min(409, 18 * lines + 8));
    }
}
