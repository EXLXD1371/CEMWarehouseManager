package cn.edu.hgcm.warehouse;

import static cn.edu.hgcm.warehouse.Dto.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.io.IOException;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api")
class ApiController {
    private final CoreService core;
    private final ExcelService excel;
    private final MovementService movements;
    private final AvatarService avatars;
    private final EmployeeExcelService employeeExcel;

    ApiController(CoreService core, ExcelService excel, MovementService movements, AvatarService avatars, EmployeeExcelService employeeExcel) {
        this.core = core; this.excel = excel; this.movements = movements; this.avatars = avatars;
        this.employeeExcel = employeeExcel;
    }

    @GetMapping("/auth/csrf") Map<String, String> csrf(CsrfToken token) { return Map.of("token", token.getToken(), "headerName", token.getHeaderName()); }
    @GetMapping("/auth/me") EmployeeView me() { return core.me(); }
    @PutMapping("/profile") EmployeeView profile(@Valid @RequestBody ProfileInput input) { return core.profile(input); }
    @PostMapping("/profile/password") void password(@Valid @RequestBody PasswordInput input, HttpServletRequest request) throws jakarta.servlet.ServletException {
        core.password(input); request.logout(); request.getSession().invalidate();
    }
    @PostMapping("/profile/avatar") EmployeeView avatar(@RequestParam MultipartFile file) throws IOException { return avatars.upload(file); }
    @GetMapping("/avatars/{name}") ResponseEntity<byte[]> avatar(@PathVariable String name) throws IOException {
        return ResponseEntity.ok().contentType(MediaType.IMAGE_PNG).body(avatars.read(name));
    }
    @GetMapping("/employees") List<EmployeeView> employees() { return core.employees(); }
    @GetMapping("/employees/template") ResponseEntity<byte[]> employeeTemplate() throws IOException {
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=employee-template.xlsx")
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(employeeExcel.template());
    }
    @PostMapping("/employees/import") Map<String, Integer> importEmployees(@RequestParam MultipartFile file,
            @RequestParam String initialPassword) throws IOException {
        return Map.of("inserted", employeeExcel.importEmployees(file, initialPassword));
    }
    @DeleteMapping("/employees/{id}") @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
    void deleteEmployee(@PathVariable String id) { core.deleteEmployee(id); }
    @PostMapping("/employees") EmployeeView addEmployee(@Valid @RequestBody EmployeeInput input) { return core.saveEmployee(input, true); }
    @PutMapping("/employees/{id}") EmployeeView editEmployee(@PathVariable String id, @Valid @RequestBody EmployeeInput input) {
        if (!id.equals(input.id())) throw Rules.bad("不能修改学号");
        return core.saveEmployee(input, false);
    }
    @GetMapping("/catalog") Catalog catalog() { return core.catalog(); }
    @GetMapping("/dashboard") Map<String, Long> dashboard() { return core.dashboard(); }
    @GetMapping("/equipment") PageResult<EquipmentView> equipment(@RequestParam(defaultValue = "") String query,
            @RequestParam(defaultValue = "") String category, @RequestParam(defaultValue = "") String state,
            @RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "20") int size) {
        return core.equipment(query, category, state, page, size);
    }
    @PostMapping("/equipment") EquipmentView addEquipment(@Valid @RequestBody EquipmentInput input) { return core.saveEquipment(input, true); }
    @PutMapping("/equipment/{id}") EquipmentView editEquipment(@PathVariable String id, @Valid @RequestBody EquipmentInput input) {
        return core.updateEquipment(id, input);
    }
    @PostMapping("/equipment/{id}/archive") void archive(@PathVariable String id, @RequestParam(defaultValue = "true") boolean archived) { core.archive(id, archived); }
    @DeleteMapping("/equipment/{id}") void deleteEquipment(@PathVariable String id) { core.deleteEquipment(id); }
    @GetMapping("/equipment/template") ResponseEntity<byte[]> template() throws IOException {
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=equipment-template.xlsx")
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")).body(excel.template());
    }
    @PostMapping("/equipment/import") Map<String, Integer> importEquipment(@RequestParam MultipartFile file) throws IOException { return Map.of("inserted", excel.importEquipment(file)); }
    @GetMapping("/borrowers") List<BorrowerView> borrowers(@RequestParam(defaultValue = "") String query) { return core.borrowers(query); }
    @GetMapping("/departments") List<String> departments() { return core.departments(); }
    @GetMapping("/loans") PageResult<LoanView> loans(@RequestParam(defaultValue = "") String query,
            @RequestParam(defaultValue = "") String state, @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) { return core.loans(query, state, page, size); }
    @GetMapping("/loans/{id}") LoanView loan(@PathVariable Long id) { return core.loan(id); }
    @PostMapping("/loans") LoanView createLoan(@Valid @RequestBody LoanInput input) { return core.createLoan(input); }
    @PostMapping("/loans/{id}/checkout") LoanView checkout(@PathVariable Long id, @Valid @RequestBody ItemSelection input) { return core.operate(id, input, false); }
    @PostMapping("/loans/{id}/return") LoanView returnItems(@PathVariable Long id, @Valid @RequestBody ItemSelection input) { return core.operate(id, input, true); }
    @GetMapping("/history") PageResult<MovementView> history(@RequestParam(defaultValue = "") String query,
            @RequestParam(defaultValue = "") String operation, @RequestParam(defaultValue = "") String state,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "20") int size) {
        return movements.history(query, operation, state, from, to, page, size);
    }
}
