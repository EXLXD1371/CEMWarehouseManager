package cn.edu.hgcm.warehouse;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import java.io.*;
import java.time.Clock;
import java.util.*;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

class EmployeeExcelServiceTest {
    Employees employees = mock(Employees.class);
    PasswordEncoder encoder = mock(PasswordEncoder.class);
    CoreService core = new CoreService(employees, mock(Equipments.class), mock(Warehouses.class), mock(Categories.class),
            mock(Borrowers.class), mock(Departments.class), mock(LoanOrders.class), mock(LoanItems.class), encoder, Clock.systemUTC());
    EmployeeExcelService excel = new EmployeeExcelService(core, employees);
    Employee actor;

    @BeforeEach void authenticate() {
        actor = new Employee(); actor.id = "LinXiudeng"; actor.role = "SUPER_ADMIN";
        when(employees.lock(actor.id)).thenReturn(Optional.of(actor));
        when(employees.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(encoder.encode(any())).thenReturn("hashed-password");
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(actor.id, "", List.of()));
    }
    @AfterEach void clear() { SecurityContextHolder.clearContext(); }

    static MockMultipartFile file(String[]... rows) throws IOException {
        try (Workbook workbook = new XSSFWorkbook(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet("员工导入");
            String[] headers = {"学号", "姓名", "联系电话", "角色", "是否有借出权限"};
            Row header = sheet.createRow(0);
            for (int i = 0; i < headers.length; i++) header.createCell(i).setCellValue(headers[i]);
            for (int i = 0; i < rows.length; i++) {
                Row row = sheet.createRow(i + 1);
                for (int j = 0; j < rows[i].length; j++) row.createCell(j).setCellValue(rows[i][j]);
            }
            workbook.write(output);
            return new MockMultipartFile("file", "employees.xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", output.toByteArray());
        }
    }

    @Test void templateHasFiveColumnsTextIdentifiersAndRoleAwareChoices() throws Exception {
        for (String role : List.of("ADMIN", "SUPER_ADMIN")) {
            actor.role = role;
            try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(excel.template()))) {
                Sheet sheet = workbook.getSheetAt(0);
                assertEquals(5, sheet.getRow(0).getLastCellNum());
                assertEquals("是否有借出权限", sheet.getRow(0).getCell(4).getStringCellValue());
                assertEquals(0, sheet.getLastRowNum());
                assertEquals("@", sheet.getColumnStyle(0).getDataFormatString());
                assertEquals("@", sheet.getColumnStyle(2).getDataFormatString());
                assertEquals(role.equals("ADMIN") ? 1 : 2,
                        sheet.getDataValidations().getFirst().getValidationConstraint().getExplicitListValues().length);
            }
        }
    }

    @Test void importsTextIdentifiersAndAppliesRolePermissions() throws Exception {
        assertEquals(3, excel.importEmployees(file(
                new String[]{"001234", "员工甲", "013800000000", "普通员工", "否"},
                new String[]{"001235", "员工乙", "013800000001", "普通员工", "是"},
                new String[]{"001236", "管理员", "013800000002", "管理员", "否"}), "test-password"));
        var captor = org.mockito.ArgumentCaptor.forClass(Employee.class);
        verify(employees, times(3)).save(captor.capture());
        var saved = captor.getAllValues();
        assertEquals("001234", saved.get(0).id); assertEquals("013800000000", saved.get(0).phone);
        assertFalse(saved.get(0).canOperate); assertTrue(saved.get(1).canOperate); assertTrue(saved.get(2).canOperate);
        assertTrue(saved.stream().allMatch(e -> e.enabled && !e.deleted && e.passwordHash.equals("hashed-password")));
    }

    @ParameterizedTest
    @CsvSource({"0,''", "1,''", "2,''", "3,超级管理员", "3,未知角色", "4,maybe", "4,''"})
    void invalidRowsRejectWholeBatchWithLineNumber(int column, String value) throws Exception {
        String[] invalid = {"001235", "员工乙", "13800000001", "普通员工", "否"};
        invalid[column] = value;
        var error = assertThrows(ResponseStatusException.class, () -> excel.importEmployees(file(
                new String[]{"001234", "员工甲", "13800000000", "普通员工", "是"}, invalid), "test-password"));
        assertTrue(error.getReason().contains("第 3 行"));
        verify(employees, never()).save(any());
    }

    @Test void rejectsDuplicatesCrossedIdentifiersAndExistingDeletedAccounts() throws Exception {
        for (String[] second : List.of(
                new String[]{"001234", "乙", "13800000001", "普通员工", "否"},
                new String[]{"001235", "乙", "13800000000", "普通员工", "否"},
                new String[]{"13800000000", "乙", "001234", "普通员工", "否"})) {
            assertThrows(ResponseStatusException.class, () -> excel.importEmployees(file(
                    new String[]{"001234", "甲", "13800000000", "普通员工", "否"}, second), "test-password"));
        }
        when(employees.existsById("001234")).thenReturn(true);
        assertThrows(ResponseStatusException.class, () -> excel.importEmployees(file(
                new String[]{"001234", "甲", "13800000000", "普通员工", "否"}), "test-password"));
        verify(employees, never()).save(any());
    }

    @Test void enforcesRoleBoundaryAndPasswordAndRejectsInvalidFiles() throws Exception {
        var file = file(new String[]{"001234", "甲", "13800000000", "管理员", "否"});
        actor.role = "ADMIN";
        assertThrows(ResponseStatusException.class, () -> excel.importEmployees(file, "test-password"));
        actor.role = "USER";
        assertThrows(ResponseStatusException.class, excel::template);
        assertThrows(ResponseStatusException.class, () -> excel.importEmployees(file, "test-password"));
        actor.role = "SUPER_ADMIN";
        assertThrows(ResponseStatusException.class, () -> excel.importEmployees(file, "short"));
        assertThrows(ResponseStatusException.class, () -> excel.importEmployees(file, "长".repeat(25)));
        assertThrows(ResponseStatusException.class, () -> excel.importEmployees(file(), "test-password"));
        assertThrows(ResponseStatusException.class, () -> excel.importEmployees(new MockMultipartFile("file", new byte[]{1, 2, 3}), "test-password"));
        verify(employees, never()).save(any());
    }

    @Test void rejectsNumericIdentifiersFormulasAndWrongHeaders() throws Exception {
        for (int kind = 0; kind < 3; kind++) {
            try (Workbook workbook = WorkbookFactory.create(file(new String[]{"001234", "甲", "13800000000", "普通员工", "否"}).getInputStream());
                    ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                Sheet sheet = workbook.getSheetAt(0);
                if (kind == 0) sheet.getRow(1).getCell(0).setCellValue(1234);
                if (kind == 1) sheet.getRow(1).getCell(1).setCellFormula("1+1");
                if (kind == 2) sheet.getRow(0).getCell(0).setCellValue("错误表头");
                workbook.write(output);
                assertThrows(ResponseStatusException.class, () -> excel.importEmployees(new MockMultipartFile("file", output.toByteArray()), "test-password"));
            }
        }
        verify(employees, never()).save(any());
    }
}
