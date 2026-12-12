package cn.edu.hgcm.warehouse;

import static org.junit.jupiter.api.Assertions.*;
import static cn.edu.hgcm.warehouse.Dto.*;
import static cn.edu.hgcm.warehouse.TaskService.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** Runs only against an explicitly configured dedicated MySQL database ending in _test. */
@SpringBootTest
@org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "TEST_DB_URL", matches = ".+")
class MySqlWorkflowTest {
    @Autowired CoreService core;
    @Autowired Equipments equipment;
    @Autowired Employees employees;
    @Autowired MovementService movements;
    @Autowired EmployeeExcelService employeeExcel;
    @Autowired TaskService tasks;
    @Autowired LoanItems loanItems;
    @Autowired org.springframework.test.web.servlet.MockMvc mvc;

    @Test void taskHttpContractIncludesPersistedCompletionAndChecksPermissions() throws Exception {
        String title = "直播-" + UUID.randomUUID();
        String request = """
                {"activity":{"title":"%s","startsAt":"2026-12-20T10:00","location":"礼堂","level":"市级",
                 "leader":{"name":"小王","phone":"01234"},"participants":[],
                 "groups":[{"kind":"直播","deadline":null,"live":{"roaming":1,"fixed":2,"special":""},"positions":[]}]},
                 "assets":[]}
                """.formatted(title);
        mvc.perform(get("/api/tasks")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/tasks").with(user("LinXiudeng")).contentType("application/json").content(request))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/tasks").with(user("LinXiudeng")).with(csrf()).contentType("application/json")
                .content(request.replace("市级", "非法"))).andExpect(status().isBadRequest());
        var response = mvc.perform(post("/api/tasks").with(user("LinXiudeng")).with(csrf())
                .contentType("application/json").content(request)).andExpect(status().isOk())
                .andExpect(jsonPath("$.completed").value(false)).andExpect(jsonPath("$.revision").value(0))
                .andReturn().getResponse();
        long id = new tools.jackson.databind.json.JsonMapper().readTree(response.getContentAsByteArray()).get("id").asLong();
        mvc.perform(put("/api/tasks/" + id + "/completion").with(user("LinXiudeng")).with(csrf())
                .contentType("application/json").content("{\"revision\":0,\"completed\":true}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.revision").value(1));
        mvc.perform(get("/api/tasks").param("query", title).with(user("LinXiudeng")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].completed").value(true))
                .andExpect(jsonPath("$.items[0].leader").value("小王"))
                .andExpect(jsonPath("$.items[0].revision").value(1));
        mvc.perform(get("/api/tasks/" + id + "/export?includeAssets=false&revision=1").with(user("LinXiudeng")))
                .andExpect(status().isOk()).andExpect(header().exists("Content-Disposition"));
    }

    @Test void taskEntriesKeepDistinctSnapshotsAndDoNotCheckOutEquipment() throws Exception {
        try {
            auth("LinXiudeng");
            String code = asset(), second = asset();
            String title = "活动-" + UUID.randomUUID();
            Position position = new Position("主机位", "全景", List.of(code), "SD", "小李");
            Activity activity = new Activity(title, "院级", LocalDateTime.now().withNano(0), "礼堂",
                    new Person("负责人", "001234"), List.of(new Person("小李", "001235")),
                    List.of(new Group("图片", "当天", null, List.of(position)),
                            new Group("视频", "次日", null, List.of()),
                            new Group("直播", null, new Live(1, 2, "航拍"), List.of(position))));
            Input input = new Input(null, activity, List.of(new Selection(code, "备用电池"), new Selection(second, null)));
            var first = tasks.save(null, input);
            var next = tasks.save(null, input);
            assertNotEquals(first.id(), next.id());
            assertEquals(first, tasks.get(first.id()));
            var list = tasks.list(title, 1);
            assertEquals(2, list.total());
            assertEquals(next.id(), list.items().getFirst().getId());
            assertFalse(list.items().getFirst().getCompleted());
            var done = tasks.complete(first.id(), new Completion(first.revision(), true));
            assertTrue(tasks.get(first.id()).completed());
            assertTrue(tasks.list(title, 1).items().getLast().getCompleted());
            assertFalse(tasks.get(next.id()).completed());
            assertThrows(org.springframework.web.server.ResponseStatusException.class,
                    () -> tasks.complete(first.id(), new Completion(first.revision(), false)));
            assertEquals(1, core.equipment(code, "", "AVAILABLE", 1, 20).total());
            assertTrue(loanItems.findByEquipmentIdOrderByIdDesc(code).isEmpty());
            for (boolean include : List.of(true, false)) {
                byte[] bytes = TaskWorkbook.export(first, include);
                try (var book = new org.apache.poi.xssf.usermodel.XSSFWorkbook(new java.io.ByteArrayInputStream(bytes))) {
                    var sheet = book.getSheetAt(0);
                    assertEquals(org.apache.poi.ss.usermodel.PrintSetup.A4_PAPERSIZE, sheet.getPrintSetup().getPaperSize());
                    assertEquals(include, sheet.getRow(sheet.getLastRowNum()).getCell(0).toString().equals(second));
                    assertTrue(sheet.getRow(0).getCell(0).toString().contains(title));
                }
            }
            core.deleteEquipment(code);
            assertThrows(org.springframework.web.server.ResponseStatusException.class, () -> tasks.save(null, input));
            var edit = new Input(done.revision(), activity, List.of(new Selection(code, "调整备注")));
            var revised = tasks.save(first.id(), edit);
            assertTrue(revised.completed());
            assertEquals("自动测试设备", revised.details().assets().getFirst().name());
            assertEquals(next, tasks.get(next.id()));
            assertThrows(org.springframework.web.server.ResponseStatusException.class, () -> tasks.save(first.id(), edit));
            assertThrows(org.springframework.web.server.ResponseStatusException.class,
                    () -> tasks.save(null, new Input(null, activity, List.of(new Selection(second, "")))));
            assertThrows(org.springframework.web.server.ResponseStatusException.class,
                    () -> tasks.save(null, new Input(null, activity, List.of(new Selection(code, ""), new Selection(code, "")))));
            String user = "tasks-" + UUID.randomUUID().toString().substring(0, 8);
            core.saveEmployee(new EmployeeInput(user, "普通员工", null, "test-task-password", "USER", false, true), true);
            auth(user);
            assertEquals(revised, tasks.get(first.id()));
            assertEquals(403, assertThrows(org.springframework.web.server.ResponseStatusException.class,
                    () -> tasks.complete(first.id(), new Completion(revised.revision(), false))).getStatusCode().value());
            assertEquals(403, assertThrows(org.springframework.web.server.ResponseStatusException.class,
                    () -> tasks.save(null, input)).getStatusCode().value());
            assertEquals(2, tasks.list(title, 1).total());
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @Test void employeeImportIsAtomicAndUsesRealAccountPermissions() throws Exception {
        try {
            auth("LinXiudeng");
            String prefix = "import-" + UUID.randomUUID().toString().substring(0, 8);
            var valid = EmployeeExcelServiceTest.file(
                    new String[]{prefix + "1", "导入员工", prefix + "-phone1", "普通员工", "是"},
                    new String[]{prefix + "2", "导入管理员", prefix + "-phone2", "管理员", "否"});
            assertEquals(2, employeeExcel.importEmployees(valid, "test-import-password"));
            assertTrue(employees.findById(prefix + "1").orElseThrow().canOperate);
            assertTrue(employees.findById(prefix + "2").orElseThrow().canOperate);
            var invalid = EmployeeExcelServiceTest.file(
                    new String[]{prefix + "3", "不应保存", prefix + "-phone3", "普通员工", "否"},
                    new String[]{prefix + "1", "重复账号", prefix + "-phone4", "普通员工", "否"});
            assertThrows(org.springframework.web.server.ResponseStatusException.class,
                    () -> employeeExcel.importEmployees(invalid, "test-import-password"));
            assertFalse(employees.existsById(prefix + "3"));
            auth(prefix + "2");
            assertThrows(org.springframework.web.server.ResponseStatusException.class, () -> employeeExcel.importEmployees(
                    EmployeeExcelServiceTest.file(new String[]{prefix + "4", "越权管理员", prefix + "-phone4", "管理员", "否"}), "test-import-password"));
            assertFalse(employees.existsById(prefix + "4"));
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @DynamicPropertySource static void database(DynamicPropertyRegistry registry) {
        String url = System.getenv("TEST_DB_URL");
        if (url == null || !url.matches("jdbc:mysql://[^/]+/[a-zA-Z0-9_]+_test(?:\\?.*)?")) throw new IllegalStateException("Test database must end in _test");
        registry.add("spring.datasource.url", () -> url);
        registry.add("spring.datasource.username", () -> System.getenv("TEST_DB_USER"));
        registry.add("spring.datasource.password", () -> System.getenv("TEST_DB_PASSWORD"));
        registry.add("app.bootstrap-password", () -> "test-only-" + UUID.randomUUID());
    }

    private void auth(String id) { SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(id, "", List.of())); }
    @Test void employeeDeletionPreservesLoansAndAllowsAnotherOperatorToReturn() {
        try {
            auth("LinXiudeng");
            String id = "delete-" + UUID.randomUUID().toString().substring(0, 8);
            String device = asset();
            core.saveEmployee(new EmployeeInput(id, "待删除员工", null, "test-delete-password", "USER", true, true), true);
            auth(id);
            BorrowerInput person = new BorrowerInput("删除测试借用人", id, "test-phone", "个人借用");
            var loan = core.createLoan(new LoanInput(person, LocalDateTime.now(), null, List.of(device), true));
            auth("LinXiudeng");
            core.deleteEmployee(id);
            assertTrue(employees.findById(id).orElseThrow().deleted);
            assertFalse(core.employees().stream().anyMatch(e -> e.id().equals(id)));
            assertEquals("待删除员工（" + id + "）", core.loan(loan.id()).createdBy());
            assertEquals("待删除员工（" + id + "）", core.loan(loan.id()).items().getFirst().checkedOutBy());
            assertThrows(org.springframework.web.server.ResponseStatusException.class, () -> core.saveEmployee(
                    new EmployeeInput(id, "另一个人", null, "test-delete-password", "USER", true, true), true));
            auth(id);
            assertThrows(org.springframework.web.server.ResponseStatusException.class, core::me);
            assertThrows(org.springframework.web.server.ResponseStatusException.class,
                    () -> core.operate(loan.id(), new ItemSelection(List.of(loan.items().getFirst().id())), true));
            auth("LinXiudeng");
            assertEquals(1, core.operate(loan.id(), new ItemSelection(List.of(loan.items().getFirst().id())), true).returned());
            var history = movements.history(id, "", "", null, null, 1, 20);
            assertEquals(2, history.total());
            assertTrue(history.items().stream().anyMatch(row -> row.operator().equals("待删除员工（" + id + "）")));
        } finally {
            SecurityContextHolder.clearContext();
        }
    }
    @Test void movementsReflectActualPartialHandoversAndAreManagerOnly() {
        auth("LinXiudeng");
        String first = asset(), second = asset();
        var day = java.time.LocalDate.now();
        BorrowerInput borrower = new BorrowerInput("流水测试借用人", "movement-" + UUID.randomUUID().toString().substring(0, 8), "test-phone", "个人借用");
        LoanView loan = core.createLoan(new LoanInput(borrower, day.minusDays(2).atTime(9, 0), day.minusDays(1), List.of(first, second), false));
        assertEquals(0, movements.history(borrower.studentId(), "", "", null, null, 1, 20).total());
        core.operate(loan.id(), new ItemSelection(List.of(loan.items().get(0).id())), false);
        assertEquals(1, movements.history(borrower.studentId(), "", "", null, null, 1, 20).total());
        core.operate(loan.id(), new ItemSelection(List.of(loan.items().get(1).id())), false);
        core.operate(loan.id(), new ItemSelection(List.of(loan.items().get(0).id())), true);
        var history = movements.history(borrower.studentId(), "", "", null, null, 1, 20);
        assertEquals(3, history.total());
        assertEquals(1, movements.history(borrower.studentId(), "RETURN", "RETURNED_LATE", day, day, 1, 20).total());
        assertEquals(1, movements.history(borrower.studentId(), "", "OVERDUE", null, null, 1, 20).total());
        assertTrue(history.items().stream().allMatch(row -> row.borrower().studentId().equals(borrower.studentId()) && row.operator().contains("LinXiudeng")));
        core.operate(loan.id(), new ItemSelection(List.of(loan.items().get(1).id())), true);
        String ordinary = "movement-user-" + UUID.randomUUID().toString().substring(0, 8);
        core.saveEmployee(new EmployeeInput(ordinary, "普通员工", null, "test-movement-password", "USER", false, true), true);
        auth(ordinary);
        assertThrows(org.springframework.web.server.ResponseStatusException.class,
                () -> movements.history("", "", "", null, null, 1, 20));
        SecurityContextHolder.clearContext();
    }
    private String asset() {
        for (int i = 1000; i < 9999; i++) {
            String id = "0101" + i;
            if (!equipment.existsById(id)) { core.saveEquipment(new EquipmentInput(id, "自动测试设备", "0101", null, null), true); return id; }
        }
        throw new IllegalStateException("No free test codes");
    }
    private EquipmentInput change(String id, String state) {
        return new EquipmentInput(id, "自动测试设备", id.substring(0, 4), null, "原备注", state);
    }

    @Test void equipmentStatesBlockCheckoutAndActiveLoansCannotBeOverridden() {
        auth("LinXiudeng");
        String id = asset();
        BorrowerInput person = new BorrowerInput("状态测试", "state-" + UUID.randomUUID().toString().substring(0, 8), "test-phone", "个人借用");
        for (String state : List.of("DAMAGED", "INTERNAL", "BORROWED")) {
            var view = core.updateEquipment(id, change(id, state));
            assertFalse(view.available());
            assertEquals(state, view.state());
            assertEquals(1, core.equipment(id, "", state, 1, 20).total());
            assertThrows(org.springframework.web.server.ResponseStatusException.class,
                    () -> core.createLoan(new LoanInput(person, LocalDateTime.now(), null, List.of(id), true)));
        }
        assertEquals(0, movements.history(person.studentId(), "", "", null, null, 1, 20).total());
        assertThrows(org.springframework.web.server.ResponseStatusException.class, () -> core.deleteEquipment(id));
        core.updateEquipment(id, change(id, "AVAILABLE"));
        var loan = core.createLoan(new LoanInput(person, LocalDateTime.now(), null, List.of(id), true));
        assertTrue(core.equipment(id, "", "BORROWED", 1, 20).items().getFirst().activeLoan());
        for (String state : List.of("AVAILABLE", "DAMAGED", "INTERNAL")) {
            assertThrows(org.springframework.web.server.ResponseStatusException.class, () -> core.updateEquipment(id, change(id, state)));
        }
        assertThrows(org.springframework.web.server.ResponseStatusException.class, () -> core.deleteEquipment(id));
        core.updateEquipment(id, change(id, "BORROWED"));
        core.operate(loan.id(), new ItemSelection(List.of(loan.items().getFirst().id())), true);
        assertTrue(core.equipment(id, "", "AVAILABLE", 1, 20).items().getFirst().available());
        SecurityContextHolder.clearContext();
    }

    @Test void recodingAndDeletionPreserveHandoverSnapshotsAndProtectReservedCodes() {
        auth("LinXiudeng");
        String original = asset();
        String recoded = "0201" + original.substring(4);
        while (equipment.existsById(recoded)) { original = asset(); recoded = "0201" + original.substring(4); }
        final String oldId = original, newId = recoded;
        BorrowerInput person = new BorrowerInput("改分类测试", "recode-" + UUID.randomUUID().toString().substring(0, 8), "test-phone", "个人借用");
        var loan = core.createLoan(new LoanInput(person, LocalDateTime.now(), null, List.of(oldId), true));
        var view = core.updateEquipment(oldId, new EquipmentInput(newId, "更名后的设备", "0201", null, "原备注", "BORROWED"));
        assertEquals("0201", view.categoryId());
        assertEquals(0, core.equipment(oldId, "", "", 1, 20).total());
        assertEquals(oldId, core.loan(loan.id()).items().getFirst().equipmentId());
        assertEquals("自动测试设备", core.loan(loan.id()).items().getFirst().equipmentName());
        core.operate(loan.id(), new ItemSelection(List.of(loan.items().getFirst().id())), true);
        core.deleteEquipment(newId);
        assertEquals(0, core.equipment(newId, "", "", 1, 20).total());
        var history = movements.history(person.studentId(), "", "", null, null, 1, 20);
        assertEquals(2, history.total());
        assertTrue(history.items().stream().allMatch(row -> row.equipmentId().equals(oldId) && row.equipmentName().equals("自动测试设备")));
        assertThrows(org.springframework.web.server.ResponseStatusException.class, () -> core.saveEquipment(change(oldId, "AVAILABLE"), true));
        assertThrows(org.springframework.web.server.ResponseStatusException.class, () -> core.saveEquipment(change(newId, "AVAILABLE"), true));
        assertThrows(org.springframework.web.server.ResponseStatusException.class, () -> core.archive(newId, false));
        SecurityContextHolder.clearContext();
    }

    @Test void administratorCanEditDeleteAndOrdinaryEmployeeCannot() {
        auth("LinXiudeng");
        String id = asset(), collision = asset();
        String admin = "asset-admin-" + UUID.randomUUID().toString().substring(0, 8);
        String user = "asset-user-" + UUID.randomUUID().toString().substring(0, 8);
        core.saveEmployee(new EmployeeInput(admin, "资产管理员", null, "test-asset-password", "ADMIN", true, true), true);
        core.saveEmployee(new EmployeeInput(user, "普通员工", null, "test-asset-password", "USER", true, true), true);
        auth(user);
        assertThrows(org.springframework.web.server.ResponseStatusException.class, () -> core.updateEquipment(id, change(id, "DAMAGED")));
        assertThrows(org.springframework.web.server.ResponseStatusException.class, () -> core.deleteEquipment(id));
        auth(admin);
        assertEquals("DAMAGED", core.updateEquipment(id, change(id, "DAMAGED")).state());
        assertThrows(org.springframework.web.server.ResponseStatusException.class, () -> core.updateEquipment(id, change(collision, "AVAILABLE")));
        assertEquals("DAMAGED", core.equipment(id, "", "", 1, 20).items().getFirst().state());
        core.archive(id, true);
        core.archive(id, false);
        assertFalse(core.equipment(id, "", "", 1, 20).items().getFirst().available());
        core.deleteEquipment(id);
        assertEquals(0, core.equipment(id, "", "", 1, 20).total());
        assertThrows(org.springframework.web.server.ResponseStatusException.class,
                () -> core.createLoan(new LoanInput(new BorrowerInput("已删除测试", "deleted-test", "test-phone", "个人借用"), LocalDateTime.now(), null, List.of(id), true)));
        SecurityContextHolder.clearContext();
    }

    @Test void catalogUsesExactWorkbookHints() {
        auth("LinXiudeng");
        var catalog = core.catalog();
        assertEquals("顺序编号", catalog.categories().stream().filter(c -> c.id().equals("0101")).findFirst().orElseThrow().hint());
        assertEquals(List.of("01E卡口", "02EF卡口", "03A卡口", "04RF卡口"), catalog.categories().stream().filter(c -> c.id().equals("0104")).findFirst().orElseThrow().hint().lines().toList());
        assertEquals("顺序编号（00）", catalog.categories().stream().filter(c -> c.id().equals("0312")).findFirst().orElseThrow().hint());
        SecurityContextHolder.clearContext();
    }
    @Test void partialReturnAndConcurrentCheckoutUseRealTransactions() throws Exception {
        auth("LinXiudeng");
        String first = asset(), second = asset();
        String student = "test-" + UUID.randomUUID().toString().substring(0, 10);
        BorrowerInput borrower = new BorrowerInput("测试借用人", student, "test-phone", "个人借用");
        LoanView loan = core.createLoan(new LoanInput(borrower, LocalDateTime.now(), null, List.of(first, second), true));
        assertFalse(employees.existsById(student));
        LoanView partial = core.operate(loan.id(), new ItemSelection(List.of(loan.items().getFirst().id())), true);
        assertEquals(1, partial.returned()); assertEquals(1, partial.outstanding());
        assertThrows(RuntimeException.class, () -> core.operate(loan.id(), new ItemSelection(List.of(loan.items().getFirst().id())), true));
        core.operate(loan.id(), new ItemSelection(List.of(loan.items().getLast().id())), true);
        List<LoanView> drafts = List.of(
                core.createLoan(new LoanInput(borrower, LocalDateTime.now(), null, List.of(first), false)),
                core.createLoan(new LoanInput(borrower, LocalDateTime.now(), null, List.of(first), false)));
        String other = "test-op-" + UUID.randomUUID().toString().substring(0, 8);
        core.saveEmployee(new EmployeeInput(other, "并发操作员", null, "temporary-test-password", "USER", true, true), true);
        CyclicBarrier barrier = new CyclicBarrier(2);
        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            List<Future<Boolean>> futures = new ArrayList<>();
            for (int i = 0; i < 2; i++) {
                final int index = i;
                futures.add(executor.submit(() -> {
                    auth(index == 0 ? "LinXiudeng" : other);
                    try {
                        barrier.await(10, TimeUnit.SECONDS);
                        core.operate(drafts.get(index).id(), new ItemSelection(List.of(drafts.get(index).items().getFirst().id())), false);
                        return true;
                    } catch (org.springframework.web.server.ResponseStatusException conflict) { return false; }
                    finally { SecurityContextHolder.clearContext(); }
                }));
            }
            int successful = 0;
            for (Future<Boolean> future : futures) if (future.get(20, TimeUnit.SECONDS)) successful++;
            assertEquals(1, successful, "Only one simultaneous checkout may succeed");
            auth("LinXiudeng");
            List<LoanView> persisted = drafts.stream().map(d -> core.loan(d.id())).toList();
            assertEquals(1, persisted.stream().mapToLong(LoanView::outstanding).sum());
            assertEquals(1, persisted.stream().mapToLong(LoanView::pending).sum());
        } finally { SecurityContextHolder.clearContext(); }
    }
}
