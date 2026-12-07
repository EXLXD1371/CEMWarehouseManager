package cn.edu.hgcm.warehouse;

import static cn.edu.hgcm.warehouse.Dto.*;
import static cn.edu.hgcm.warehouse.Rules.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
class MovementService {
    private final CoreService core;
    private final LoanOrders orders;
    private final LoanItems items;
    private final Equipments equipment;
    private final Employees employees;

    MovementService(CoreService core, LoanOrders orders, LoanItems items, Equipments equipment, Employees employees) {
        this.core = core;
        this.orders = orders;
        this.items = items;
        this.equipment = equipment;
        this.employees = employees;
    }

    public PageResult<MovementView> history(String query, String operation, String state,
                                            LocalDate from, LocalDate to, int page, int size) {
        core.requireManager();
        if (!Set.of("", "CHECKOUT", "RETURN").contains(operation)) throw bad("无效的操作类型");
        if (!Set.of("", "OUTSTANDING", "OVERDUE", "RETURNED", "RETURNED_LATE").contains(state)) throw bad("无效的归还状态");
        if (from != null && to != null && from.isAfter(to)) throw bad("开始日期不能晚于结束日期");
        Map<Long, LoanOrder> orderMap = orders.findAll().stream().collect(Collectors.toMap(o -> o.id, Function.identity()));
        Map<String, Equipment> equipmentMap = equipment.findAll().stream().collect(Collectors.toMap(e -> e.id, Function.identity()));
        Map<String, Employee> employeeMap = employees.findAll().stream().collect(Collectors.toMap(e -> e.id, Function.identity()));
        LocalDateTime now = core.now();
        List<MovementView> movements = new ArrayList<>();
        for (LoanItem item : items.findAll()) {
            // Drafts have no physical handover and therefore no movement record.
            if (item.checkedOutAt == null) continue;
            LoanOrder order = orderMap.get(item.orderId);
            if (order == null) throw new IllegalStateException("借还明细缺少借用单：" + item.id);
            String name = item.equipmentNameSnapshot != null ? item.equipmentNameSnapshot
                    : Optional.ofNullable(equipmentMap.get(item.equipmentId)).map(e -> e.name).orElse("");
            String checkedOutBy = employeeLabel(item.checkedOutBy, employeeMap);
            String returnedBy = employeeLabel(item.returnedBy, employeeMap);
            String stateValue = status(item.checkedOutAt, item.returnedAt, order.expectedOn, now);
            movements.add(view(order, item, "CHECKOUT", item.checkedOutAt, checkedOutBy, name, checkedOutBy, returnedBy, stateValue));
            if (item.returnedAt != null) {
                movements.add(view(order, item, "RETURN", item.returnedAt, returnedBy, name, checkedOutBy, returnedBy, stateValue));
            }
        }
        String search = query.strip().toLowerCase(Locale.ROOT);
        List<MovementView> filtered = movements.stream()
                .filter(m -> operation.isEmpty() || operation.equals(m.operation()))
                .filter(m -> state.isEmpty() || state.equals(m.status()))
                .filter(m -> from == null || !m.operatedAt().toLocalDate().isBefore(from))
                .filter(m -> to == null || !m.operatedAt().toLocalDate().isAfter(to))
                .filter(m -> searchable(m).contains(search))
                .sorted(Comparator.comparing(MovementView::operatedAt).reversed()
                        .thenComparing(MovementView::itemId, Comparator.reverseOrder())
                        .thenComparing(m -> "RETURN".equals(m.operation()) ? 0 : 1))
                .toList();
        return CoreService.page(filtered, page, size);
    }

    private MovementView view(LoanOrder order, LoanItem item, String operation, LocalDateTime time, String operator,
                              String name, String checkedOutBy, String returnedBy, String state) {
        return new MovementView(item.id + "-" + operation, order.id, item.id, operation, time, operator,
                item.equipmentCodeSnapshot != null ? item.equipmentCodeSnapshot : item.equipmentId, name, 1,
                new BorrowerView(order.borrowerName, order.borrowerStudentId, order.borrowerPhone, order.borrowerDepartment),
                order.borrowedAt, order.expectedOn, item.checkedOutAt, checkedOutBy, item.returnedAt, returnedBy, state);
    }

    private String searchable(MovementView m) {
        return String.join(" ", String.valueOf(m.orderId()), m.equipmentId(), m.equipmentName(),
                Objects.toString(m.borrower().name(), ""), Objects.toString(m.borrower().studentId(), ""),
                Objects.toString(m.borrower().phone(), ""), Objects.toString(m.borrower().department(), ""),
                Objects.toString(m.operator(), "")).toLowerCase(Locale.ROOT);
    }

    private String employeeLabel(String id, Map<String, Employee> employeeMap) {
        if (id == null) return null;
        Employee employee = employeeMap.get(id);
        return employee == null ? id : employee.name + "（" + id + "）";
    }
}
