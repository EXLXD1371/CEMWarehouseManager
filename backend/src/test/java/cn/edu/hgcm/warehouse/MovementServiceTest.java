package cn.edu.hgcm.warehouse;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

class MovementServiceTest {
    CoreService core = mock(CoreService.class);
    LoanOrders orders = mock(LoanOrders.class);
    LoanItems items = mock(LoanItems.class);
    Equipments equipment = mock(Equipments.class);
    Employees employees = mock(Employees.class);
    MovementService service = new MovementService(core, orders, items, equipment, employees);
    LoanOrder order;
    LoanItem returned, outstanding, pending;

    @BeforeEach void prepare() {
        order = new LoanOrder(); order.id = 7L; order.borrowerName = "借用人快照";
        order.borrowerStudentId = "20260001"; order.borrowerPhone = "13800000000";
        order.borrowerDepartment = "传媒中心"; order.borrowedAt = LocalDateTime.parse("2026-12-06T09:00:00");
        order.expectedOn = LocalDate.parse("2026-12-07");
        returned = item(1L, "01010101"); returned.returnedAt = LocalDateTime.parse("2026-12-08T00:00:00"); returned.returnedBy = "returner";
        outstanding = item(2L, "01040101");
        pending = item(3L, "01040102"); pending.checkedOutAt = null; pending.checkedOutBy = null;
        Employee checkout = new Employee(); checkout.id = "checkout"; checkout.name = "借出员工";
        Employee returner = new Employee(); returner.id = "returner"; returner.name = "归还员工";
        Equipment first = new Equipment(); first.id = returned.equipmentId; first.name = "Canon 相机";
        Equipment second = new Equipment(); second.id = outstanding.equipmentId; second.name = "镜头";
        when(core.now()).thenReturn(LocalDateTime.parse("2026-12-08T10:00:00"));
        when(orders.findAll()).thenReturn(List.of(order));
        when(items.findAll()).thenReturn(List.of(returned, outstanding, pending));
        when(equipment.findAll()).thenReturn(List.of(first, second));
        when(employees.findAll()).thenReturn(List.of(checkout, returner));
    }

    private LoanItem item(Long id, String equipmentId) {
        LoanItem item = new LoanItem(); item.id = id; item.orderId = 7L; item.equipmentId = equipmentId;
        item.checkedOutAt = LocalDateTime.parse("2026-12-07T23:59:59"); item.checkedOutBy = "checkout";
        return item;
    }

    @Test void partialReturnProducesThreeEventsAndKeepsBorrowerSeparateFromEmployees() {
        var result = service.history("", "", "", null, null, 1, 20);
        assertEquals(3, result.total());
        assertEquals("1-RETURN", result.items().getFirst().id());
        assertEquals("归还员工（returner）", result.items().getFirst().operator());
        assertEquals("借用人快照", result.items().getFirst().borrower().name());
        assertTrue(result.items().stream().allMatch(m -> m.quantity() == 1));
        assertEquals(1, result.items().stream().filter(m -> m.status().equals("OVERDUE")).count());
        assertEquals(2, result.items().stream().filter(m -> m.status().equals("RETURNED_LATE")).count());
        assertFalse(result.items().stream().anyMatch(m -> m.itemId().equals(pending.id)));
        verify(core).requireManager();
    }

    @Test void operationDateFilterIncludesMidnightAndSearchUsesSnapshotAndOperator() {
        var result = service.history("returner", "RETURN", "RETURNED_LATE", LocalDate.parse("2026-12-08"), LocalDate.parse("2026-12-08"), 1, 20);
        assertEquals(1, result.total());
        assertEquals(LocalDateTime.parse("2026-12-08T00:00:00"), result.items().getFirst().operatedAt());
        assertEquals(2, service.history("20260001", "CHECKOUT", "", LocalDate.parse("2026-12-07"), LocalDate.parse("2026-12-07"), 1, 20).total());
        assertEquals(2, service.history("canon", "", "", null, null, 1, 20).total());
        assertEquals(0, service.history("", "RETURN", "", null, LocalDate.parse("2026-12-07"), 1, 20).total());
    }

    @Test void missingExpectedDateNeverCreatesOverdueState() {
        order.expectedOn = null;
        assertEquals(0, service.history("", "", "OVERDUE", null, null, 1, 20).total());
        assertEquals(2, service.history("", "", "RETURNED", null, null, 1, 20).total());
        assertEquals(1, service.history("", "", "OUTSTANDING", null, null, 1, 20).total());
    }

    @Test void paginationAndTiesHaveStableOrderingWithReturnAfterCheckoutInSameSecond() {
        returned.returnedAt = returned.checkedOutAt;
        var first = service.history("01010101", "", "", null, null, 1, 1);
        var second = service.history("01010101", "", "", null, null, 2, 1);
        assertEquals(2, first.total());
        assertEquals("RETURN", first.items().getFirst().operation());
        assertEquals("CHECKOUT", second.items().getFirst().operation());
    }

    @Test void invalidFiltersAndRangesAreRejected() {
        assertThrows(ResponseStatusException.class, () -> service.history("", "IMPORT", "", null, null, 1, 20));
        assertThrows(ResponseStatusException.class, () -> service.history("", "", "PENDING", null, null, 1, 20));
        assertThrows(ResponseStatusException.class, () -> service.history("", "", "", LocalDate.parse("2026-12-09"), LocalDate.parse("2026-12-08"), 1, 20));
        assertThrows(ResponseStatusException.class, () -> service.history("", "", "", null, null, 0, 20));
    }

    @Test void unauthorizedEmployeeCannotReadAnyHistoryData() {
        doThrow(Rules.forbidden()).when(core).requireManager();
        assertThrows(ResponseStatusException.class, () -> service.history("", "", "", null, null, 1, 20));
        verifyNoInteractions(orders, items, equipment, employees);
    }
}
