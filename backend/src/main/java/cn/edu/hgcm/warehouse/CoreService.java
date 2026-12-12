package cn.edu.hgcm.warehouse;

import static cn.edu.hgcm.warehouse.Dto.*;
import static cn.edu.hgcm.warehouse.Rules.*;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.*;
import org.springframework.data.domain.Sort;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;

@Service
// Availability is read after acquiring the equipment lock. READ_COMMITTED ensures a
// request that waited for another checkout observes that checkout, not an earlier snapshot.
@Transactional(isolation = Isolation.READ_COMMITTED)
class CoreService {
    final Employees employees;
    final Equipments equipments;
    final Warehouses warehouses;
    final Categories categories;
    final Borrowers borrowers;
    final Departments departments;
    final LoanOrders orders;
    final LoanItems items;
    final PasswordEncoder encoder;
    final Clock clock;

    CoreService(Employees employees, Equipments equipments, Warehouses warehouses, Categories categories,
                Borrowers borrowers, Departments departments, LoanOrders orders, LoanItems items,
                PasswordEncoder encoder, Clock clock) {
        this.employees = employees;
        this.equipments = equipments;
        this.warehouses = warehouses;
        this.categories = categories;
        this.borrowers = borrowers;
        this.departments = departments;
        this.orders = orders;
        this.items = items;
        this.encoder = encoder;
        this.clock = clock;
    }

    Employee current(boolean lock) {
        String id = SecurityContextHolder.getContext().getAuthentication().getName();
        Employee employee = (lock ? employees.lock(id) : employees.findById(id)).orElseThrow(Rules::forbidden);
        if (!employee.enabled || employee.deleted) throw forbidden();
        return employee;
    }

    Employee requireManager() {
        Employee employee = current(true);
        if (!manager(employee)) throw forbidden();
        return employee;
    }

    Employee requireOperator() {
        Employee employee = current(true);
        if (!canOperate(employee)) throw forbidden();
        return employee;
    }

    Employee requireSuper() {
        Employee employee = current(true);
        if (!"SUPER_ADMIN".equals(employee.role)) throw forbidden();
        return employee;
    }

    EmployeeView employeeView(Employee e) {
        return new EmployeeView(e.id, e.name, e.phone, e.role, canOperate(e), e.enabled, e.avatar);
    }

    public EmployeeView me() { return employeeView(current(false)); }

    public List<EmployeeView> employees() {
        Employee actor = requireManager();
        return employees.findAll(Sort.by("id")).stream()
                .filter(e -> !e.deleted)
                .filter(e -> "SUPER_ADMIN".equals(actor.role) || "USER".equals(e.role))
                .map(this::employeeView).toList();
    }

    public EmployeeView saveEmployee(EmployeeInput input, boolean create) {
        Employee actor = requireManager();
        Employee target;
        if (create) {
            if (employees.existsById(input.id()) || employees.findByPhone(input.id()).isPresent()) throw conflict("账号已存在或与电话号码冲突");
            target = new Employee();
            target.id = input.id();
            if (input.password() == null) throw bad("新账号必须设置密码");
        } else {
            target = employees.lock(input.id()).orElseThrow(Rules::missing);
            if (target.deleted) throw missing();
            if ("SUPER_ADMIN".equals(target.role)) throw forbidden();
            if (!"SUPER_ADMIN".equals(actor.role) && !"USER".equals(target.role)) throw forbidden();
        }
        if (!"SUPER_ADMIN".equals(actor.role) && !"USER".equals(input.role())) throw forbidden();
        checkPhone(input.phone(), target.id);
        target.name = input.name().strip();
        target.phone = blankToNull(input.phone());
        target.role = input.role();
        target.canOperate = "ADMIN".equals(input.role()) || input.canOperate();
        target.enabled = input.enabled();
        if (input.password() != null) target.passwordHash = hash(input.password());
        return employeeView(employees.save(target));
    }

    public void deleteEmployee(String id) {
        Employee actor = requireManager();
        Employee target = employees.lock(id).orElseThrow(Rules::missing);
        if (actor.id.equals(id) || "LinXiudeng".equals(id) || "SUPER_ADMIN".equals(target.role)) throw forbidden();
        if (!"SUPER_ADMIN".equals(actor.role) && !"USER".equals(target.role)) throw forbidden();
        target.deleted = true;
        target.enabled = false;
        target.canOperate = false;
    }

    private void checkPhone(String phone, String id) {
        if (blankToNull(phone) == null) return;
        if (employees.findByPhone(phone).filter(e -> !e.id.equals(id)).isPresent()
                || employees.findById(phone).filter(e -> !e.id.equals(id)).isPresent()) throw conflict("联系电话已被使用或与其他账号冲突");
    }

    public EmployeeView profile(ProfileInput input) {
        Employee employee = current(true);
        checkPhone(input.phone(), employee.id);
        employee.name = input.name().strip();
        employee.phone = blankToNull(input.phone());
        return employeeView(employee);
    }

    public void password(PasswordInput input) {
        Employee employee = current(true);
        if (!encoder.matches(input.currentPassword(), employee.passwordHash)) throw bad("当前密码不正确");
        employee.passwordHash = hash(input.newPassword());
    }

    String hash(String password) {
        validatePassword(password);
        return encoder.encode(password);
    }

    void validatePassword(String password) {
        if (password == null) throw bad("请设置初始密码");
        if (password.length() < 10 || password.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72) throw bad("密码至少 10 个字符，UTF-8 编码不超过 72 字节");
    }

    public Catalog catalog() {
        current(false);
        return new Catalog(warehouses.findAll(Sort.by("id")).stream().map(w -> new WarehouseView(w.id, w.name)).toList(),
                categories.findAll(Sort.by("id")).stream().map(c -> new CategoryView(c.id, c.warehouseId, c.name, c.hint)).toList());
    }

    EquipmentView equipmentView(Equipment e) {
        List<LoanItem> history = items.findByEquipmentIdOrderByIdDesc(e.id);
        boolean active = history.stream().anyMatch(i -> i.checkedOutAt != null && i.returnedAt == null);
        String state = active ? "BORROWED" : e.state;
        return new EquipmentView(e.id, e.name, e.categoryId, e.purchasedOn, e.remark, 1, e.archived,
                !e.deleted && !e.archived && "AVAILABLE".equals(state),
                history.stream().filter(i -> i.checkedOutAt != null).findFirst().map(i -> i.orderId).orElse(null), state, active);
    }

    public PageResult<EquipmentView> equipment(String query, String category, String state, int page, int size) {
        current(false);
        String q = query.strip().toLowerCase(Locale.ROOT);
        List<EquipmentView> found = equipments.findAll(Sort.by("id")).stream()
                .filter(e -> !e.deleted)
                .filter(e -> category.isEmpty() || e.categoryId.startsWith(category))
                .filter(e -> (e.id + " " + e.name + " " + Objects.toString(e.remark, "")).toLowerCase(Locale.ROOT).contains(q))
                .map(this::equipmentView)
                .filter(e -> switch (state) {
                    case "AVAILABLE" -> e.available();
                    case "BORROWED", "DAMAGED", "INTERNAL" -> !e.archived() && state.equals(e.state());
                    case "ARCHIVED" -> e.archived();
                    default -> true;
                }).toList();
        return page(found, page, size);
    }

    public EquipmentView saveEquipment(EquipmentInput input, boolean create) {
        return writeEquipment(create ? null : input.id(), input);
    }

    public EquipmentView updateEquipment(String originalId, EquipmentInput input) {
        return writeEquipment(originalId, input);
    }

    private EquipmentView writeEquipment(String originalId, EquipmentInput input) {
        requireManager();
        Category category = categories.findById(input.categoryId()).orElseThrow(() -> bad("分类不存在"));
        if (!input.id().startsWith(category.id)) throw bad("编号前四位必须与仓库和分类一致");
        if (!input.id().matches("[0-9]{8}")) throw bad("编号必须为八位数字");
        Equipment equipment;
        Equipment original = null;
        if (originalId == null) {
            if (equipments.existsById(input.id())) throw conflict("设备编号已存在：" + input.id());
            equipment = new Equipment();
            equipment.id = input.id();
        } else {
            original = equipments.lock(originalId).filter(e -> !e.deleted).orElseThrow(Rules::missing);
            equipment = original;
            if (!originalId.equals(input.id())) {
                if (equipments.existsById(input.id())) throw conflict("设备编号已存在或已保留：" + input.id());
                equipment = new Equipment();
                equipment.id = input.id();
                equipment.archived = original.archived;
                equipment.state = original.state;
            }
        }
        boolean active = original != null && items.existsByEquipmentIdAndCheckedOutAtIsNotNullAndReturnedAtIsNull(original.id);
        String requested = input.state() == null ? (active ? "BORROWED" : equipment.state) : input.state();
        if (!Set.of("AVAILABLE", "DAMAGED", "INTERNAL", "BORROWED").contains(requested)) throw bad("无效的设备状态");
        if (active && !"BORROWED".equals(requested)) throw conflict("设备有关联的未还借用单，请先登记归还再修改状态");
        equipment.state = active ? "AVAILABLE" : requested;
        equipment.name = input.name().strip();
        equipment.categoryId = input.categoryId();
        equipment.purchasedOn = input.purchasedOn();
        equipment.remark = blankToNull(input.remark());
        equipments.saveAndFlush(equipment);
        if (original != null && original != equipment) {
            for (LoanItem item : items.findByEquipmentIdOrderByIdDesc(original.id)) {
                item.equipmentId = equipment.id;
                items.save(item);
            }
            items.flush();
            // Reserve the original code so a different physical asset cannot inherit its identity.
            original.deleted = true;
            equipments.saveAndFlush(original);
        }
        return equipmentView(equipment);
    }

    public void archive(String id, boolean archived) {
        requireManager();
        Equipment equipment = equipments.lock(id).filter(e -> !e.deleted).orElseThrow(Rules::missing);
        if ("BORROWED".equals(equipment.state) || items.existsByEquipmentIdAndCheckedOutAtIsNotNullAndReturnedAtIsNull(id)) throw conflict("设备尚未归还，不能归档");
        equipment.archived = archived;
    }

    public void deleteEquipment(String id) {
        requireManager();
        Equipment equipment = equipments.lock(id).filter(e -> !e.deleted).orElseThrow(Rules::missing);
        if ("BORROWED".equals(equipment.state) || items.existsByEquipmentIdAndCheckedOutAtIsNotNullAndReturnedAtIsNull(id)) {
            throw conflict("设备尚未归还，不能删除");
        }
        equipment.deleted = true;
    }

    public List<BorrowerView> borrowers(String query) {
        requireOperator();
        return borrowers.findAll().stream().filter(b -> (b.name + b.studentId + b.phone).contains(query.strip()))
                .limit(20).map(b -> new BorrowerView(b.name, b.studentId, b.phone, b.department)).toList();
    }

    public List<String> departments() {
        requireOperator();
        return departments.findAll(Sort.by("name")).stream().map(d -> d.name).toList();
    }

    public LoanView createLoan(LoanInput input) {
        Employee actor = requireOperator();
        if (input.expectedOn() != null && input.expectedOn().isBefore(input.borrowedAt().toLocalDate())) throw bad("预计归还日期不能早于借用日期");
        if (new HashSet<>(input.equipmentIds()).size() != input.equipmentIds().size()) throw bad("设备不能重复选择");
        BorrowerInput person = input.borrower();
        Borrower borrower = borrowers.findByStudentId(person.studentId()).orElseGet(Borrower::new);
        borrower.name = person.name();
        borrower.studentId = person.studentId();
        borrower.phone = person.phone();
        borrower.department = person.department();
        borrowers.save(borrower);
        if (!departments.existsById(person.department())) {
            Department department = new Department();
            department.name = person.department();
            departments.save(department);
        }
        LoanOrder order = new LoanOrder();
        order.borrowerName = person.name();
        order.borrowerStudentId = person.studentId();
        order.borrowerPhone = person.phone();
        order.borrowerDepartment = person.department();
        order.borrowedAt = input.borrowedAt().truncatedTo(ChronoUnit.SECONDS);
        order.expectedOn = input.expectedOn();
        order.createdAt = now();
        order.createdBy = actor.id;
        orders.saveAndFlush(order);
        for (String id : input.equipmentIds().stream().sorted().toList()) {
            Equipment equipment = equipments.lock(id).orElseThrow(Rules::missing);
            ensureAvailable(equipment);
            LoanItem item = new LoanItem();
            item.orderId = order.id;
            item.equipmentId = id;
            item.equipmentCodeSnapshot = equipment.id;
            item.equipmentNameSnapshot = equipment.name;
            if (input.checkout()) {
                item.checkedOutAt = now();
                item.checkedOutBy = actor.id;
            }
            items.saveAndFlush(item);
        }
        return loanView(order);
    }

    String availableEquipmentName(String id) {
        Equipment equipment = equipments.lock(id).orElseThrow(() -> bad("设备不存在：" + id));
        ensureAvailable(equipment);
        return equipment.name;
    }

    private void ensureAvailable(Equipment equipment) {
        if (equipment.deleted || equipment.archived || !"AVAILABLE".equals(equipment.state)
                || items.existsByEquipmentIdAndCheckedOutAtIsNotNullAndReturnedAtIsNull(equipment.id)) {
            throw conflict("设备不可借出：" + equipment.id);
        }
    }

    public LoanView operate(Long orderId, ItemSelection selection, boolean returning) {
        Employee actor = requireOperator();
        LoanOrder order = orders.lock(orderId).orElseThrow(Rules::missing);
        Set<Long> ids = new HashSet<>(selection.itemIds());
        if (ids.size() != selection.itemIds().size()) throw bad("明细不能重复选择");
        List<LoanItem> selected = items.findByOrderIdOrderById(orderId).stream().filter(i -> ids.contains(i.id))
                .sorted(Comparator.comparing(i -> i.equipmentId)).toList();
        if (selected.size() != ids.size()) throw bad("所选明细不属于此借用单");
        for (LoanItem item : selected) {
            Equipment equipment = equipments.lock(item.equipmentId).orElseThrow(Rules::missing);
            if (returning) {
                if (item.checkedOutAt == null || item.returnedAt != null) throw conflict("明细未借出或已归还：" + item.equipmentId);
                item.returnedAt = now();
                item.returnedBy = actor.id;
            } else {
                if (item.checkedOutAt != null) throw conflict("明细已经借出：" + item.equipmentId);
                ensureAvailable(equipment);
                item.equipmentCodeSnapshot = equipment.id;
                item.equipmentNameSnapshot = equipment.name;
                item.checkedOutAt = now();
                item.checkedOutBy = actor.id;
            }
            items.saveAndFlush(item);
        }
        return loanView(order);
    }

    public PageResult<LoanView> loans(String query, String state, int page, int size) {
        current(false);
        List<LoanView> result = orders.findAll(Sort.by(Sort.Direction.DESC, "id")).stream()
                .filter(o -> (o.id + o.borrowerName + o.borrowerStudentId + o.borrowerDepartment).contains(query.strip()))
                .map(this::loanView).filter(o -> state.isEmpty() || o.items().stream().anyMatch(i -> i.status().equals(state))).toList();
        return page(result, page, size);
    }

    public LoanView loan(Long id) {
        current(false);
        return loanView(orders.findById(id).orElseThrow(Rules::missing));
    }

    LoanView loanView(LoanOrder o) {
        List<ItemView> details = items.findByOrderIdOrderById(o.id).stream().map(i -> new ItemView(i.id,
                i.checkedOutAt != null && i.equipmentCodeSnapshot != null ? i.equipmentCodeSnapshot : i.equipmentId,
                i.checkedOutAt != null && i.equipmentNameSnapshot != null ? i.equipmentNameSnapshot : equipments.findById(i.equipmentId).map(e -> e.name).orElse(""), 1,
                status(i.checkedOutAt, i.returnedAt, o.expectedOn, now()), i.checkedOutAt, employeeLabel(i.checkedOutBy),
                i.returnedAt, employeeLabel(i.returnedBy))).toList();
        return new LoanView(o.id, new BorrowerView(o.borrowerName, o.borrowerStudentId, o.borrowerPhone, o.borrowerDepartment),
                o.borrowedAt, o.expectedOn, o.createdAt, employeeLabel(o.createdBy),
                details.stream().filter(i -> i.checkedOutAt() == null).count(),
                details.stream().filter(i -> i.checkedOutAt() != null && i.returnedAt() == null).count(),
                details.stream().filter(i -> i.returnedAt() != null).count(), details);
    }

    String employeeLabel(String id) {
        return id == null ? null : employees.findById(id).map(e -> e.name + "（" + id + "）").orElse(id);
    }

    public Map<String, Long> dashboard() {
        current(false);
        List<EquipmentView> assets = equipments.findAll().stream().filter(e -> !e.deleted).map(this::equipmentView).toList();
        List<LoanView> loans = orders.findAll().stream().map(this::loanView).toList();
        return Map.of("assets", (long) assets.size(), "available", assets.stream().filter(EquipmentView::available).count(),
                "outstanding", assets.stream().filter(e -> "BORROWED".equals(e.state())).count(),
                "overdue", loans.stream().flatMap(l -> l.items().stream()).filter(i -> i.status().equals("OVERDUE")).count());
    }

    LocalDateTime now() { return LocalDateTime.now(clock).truncatedTo(ChronoUnit.SECONDS); }
    static String blankToNull(String value) { return value == null || value.isBlank() ? null : value.strip(); }
    static <T> PageResult<T> page(List<T> values, int page, int size) {
        if (page < 1 || size < 1 || size > 500) throw bad("分页范围无效（每页 1～500 条）");
        int start = (int) Math.min((long) (page - 1) * size, values.size());
        return new PageResult<>(values.subList(start, Math.min(start + size, values.size())), page, size, values.size());
    }
}
