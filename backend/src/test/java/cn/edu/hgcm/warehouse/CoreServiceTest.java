package cn.edu.hgcm.warehouse;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static cn.edu.hgcm.warehouse.Dto.*;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

class CoreServiceTest {
    Employees employees = mock(Employees.class);
    Equipments equipment = mock(Equipments.class);
    Categories categories = mock(Categories.class);
    Borrowers borrowers = mock(Borrowers.class);
    LoanOrders orders = mock(LoanOrders.class);
    LoanItems items = mock(LoanItems.class);
    CoreService core = new CoreService(employees, equipment, mock(Warehouses.class), categories, borrowers,
            mock(Departments.class), orders, items, mock(PasswordEncoder.class),
            Clock.fixed(Instant.parse("2026-12-08T02:03:04Z"), ZoneId.of("Asia/Shanghai")));
    Employee actor;

    @BeforeEach void authenticate() {
        actor = new Employee(); actor.id = "LinXiudeng"; actor.name = "操作员工"; actor.role = "SUPER_ADMIN";
        when(employees.lock(actor.id)).thenReturn(Optional.of(actor));
        when(employees.findById(actor.id)).thenReturn(Optional.of(actor));
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(actor.id, "unused", List.of()));
    }
    @AfterEach void clear() { SecurityContextHolder.clearContext(); }

    @Test void permissionRevocationIsEffectiveWithExistingSession() {
        actor.role = "USER"; actor.canOperate = true; assertEquals(actor, core.requireOperator());
        actor.canOperate = false;
        assertThrows(ResponseStatusException.class, core::requireOperator);
        actor.enabled = false;
        assertThrows(ResponseStatusException.class, core::me);
    }
    @Test void adminCannotPromoteUsersOrEditAdmins() {
        actor.role = "ADMIN";
        Employee target = new Employee(); target.id = "student"; target.role = "USER";
        when(employees.lock("student")).thenReturn(Optional.of(target));
        assertThrows(ResponseStatusException.class, () -> core.saveEmployee(new EmployeeInput("student", "姓名", null, null, "ADMIN", true, true), false));
        target.role = "ADMIN";
        assertThrows(ResponseStatusException.class, () -> core.saveEmployee(new EmployeeInput("student", "姓名", null, null, "USER", false, true), false));
    }
    @Test void profileCannotModifyRoleOrPermissions() {
        actor.role = "USER"; actor.canOperate = false;
        core.profile(new ProfileInput("新姓名", null));
        assertEquals("新姓名", actor.name); assertEquals("USER", actor.role); assertFalse(actor.canOperate);
    }
    @Test void cannotSaveEquipmentUnderDifferentCategoryPrefix() {
        Category category = new Category(); category.id = "0101";
        when(categories.findById("0101")).thenReturn(Optional.of(category));
        assertThrows(ResponseStatusException.class, () -> core.saveEquipment(new EquipmentInput("02010101", "相机", "0101", null, null), true));
        verify(equipment, never()).saveAndFlush(any());
    }
    @Test void partialReturnPreservesOtherOutstandingAndOverdueLines() {
        LoanOrder order = new LoanOrder(); order.id = 1L; order.expectedOn = LocalDate.of(2026, 12, 7);
        when(orders.lock(1L)).thenReturn(Optional.of(order));
        LoanItem one = item(1L, "01010101"), two = item(2L, "01010102");
        when(items.findByOrderIdOrderById(1L)).thenReturn(List.of(one, two));
        Equipment e = new Equipment(); e.id = one.equipmentId;
        when(equipment.lock(e.id)).thenReturn(Optional.of(e));
        LoanView view = core.operate(1L, new ItemSelection(List.of(1L)), true);
        assertEquals(LocalDateTime.of(2026, 12, 8, 10, 3, 4), one.returnedAt);
        assertEquals("LinXiudeng", one.returnedBy); assertNull(two.returnedAt);
        assertEquals(1, view.returned()); assertEquals(1, view.outstanding());
        assertEquals("RETURNED_LATE", view.items().get(0).status()); assertEquals("OVERDUE", view.items().get(1).status());
        assertThrows(ResponseStatusException.class, () -> core.operate(1L, new ItemSelection(List.of(1L)), true));
    }
    @Test void cannotOperateItemsFromAnotherOrder() {
        when(orders.lock(1L)).thenReturn(Optional.of(new LoanOrder()));
        when(items.findByOrderIdOrderById(1L)).thenReturn(List.of(item(1L, "01010101")));
        assertThrows(ResponseStatusException.class, () -> core.operate(1L, new ItemSelection(List.of(99L)), true));
        verify(items, never()).saveAndFlush(any());
    }
    @Test void cannotCheckoutAlreadyBorrowedEquipment() {
        LoanOrder order = new LoanOrder(); order.id = 1L;
        when(orders.lock(1L)).thenReturn(Optional.of(order));
        LoanItem pending = item(1L, "01010101"); pending.checkedOutAt = null;
        when(items.findByOrderIdOrderById(1L)).thenReturn(List.of(pending));
        Equipment e = new Equipment(); e.id = pending.equipmentId;
        when(equipment.lock(e.id)).thenReturn(Optional.of(e));
        when(items.existsByEquipmentIdAndCheckedOutAtIsNotNullAndReturnedAtIsNull(e.id)).thenReturn(true);
        assertThrows(ResponseStatusException.class, () -> core.operate(1L, new ItemSelection(List.of(1L)), false));
        assertNull(pending.checkedOutAt);
    }
    private LoanItem item(Long id, String equipmentId) {
        LoanItem item = new LoanItem(); item.id = id; item.orderId = 1L; item.equipmentId = equipmentId;
        item.checkedOutAt = LocalDateTime.of(2026, 12, 7, 12, 0); return item;
    }
}
