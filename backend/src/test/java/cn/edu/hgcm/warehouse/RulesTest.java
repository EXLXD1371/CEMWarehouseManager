package cn.edu.hgcm.warehouse;

import static org.junit.jupiter.api.Assertions.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;

class RulesTest {
    final LocalDate due = LocalDate.of(2026, 12, 7);
    final LocalDateTime checkout = due.atTime(10, 0);

    @Test void preservesLeadingZerosAndNormalizesOnlySevenDigitIds() {
        assertEquals("01010101", Rules.normalizeLegacyId("1010101"));
        assertEquals("01010101", Rules.normalizeLegacyId("01010101"));
        assertEquals("00000001", Rules.normalizeLegacyId("00000001"));
        for (String id : new String[]{"123", "123456789", "abc12345", " 1010101", "1234567.0"}) {
            assertThrows(RuntimeException.class, () -> Rules.normalizeLegacyId(id));
        }
        assertThrows(RuntimeException.class, () -> Rules.normalizeLegacyId(null));
    }
    @Test void dueDateIncludesEntireDayAndChangesExactlyAtMidnight() {
        assertEquals("OUTSTANDING", Rules.status(checkout, null, due, due.atTime(23, 59, 59)));
        assertEquals("OVERDUE", Rules.status(checkout, null, due, due.plusDays(1).atStartOfDay()));
        assertEquals("RETURNED", Rules.status(checkout, due.atTime(23, 59, 59), due, due.plusDays(10).atStartOfDay()));
        assertEquals("RETURNED_LATE", Rules.status(checkout, due.plusDays(1).atStartOfDay(), due, due.plusDays(10).atStartOfDay()));
    }
    @Test void missingDueDateNeverInfersOverdueAndPendingIsSeparate() {
        assertEquals("OUTSTANDING", Rules.status(checkout, null, null, due.plusYears(10).atStartOfDay()));
        assertEquals("RETURNED", Rules.status(checkout, due.plusDays(3).atStartOfDay(), null, due.plusYears(1).atStartOfDay()));
        assertEquals("PENDING", Rules.status(null, null, due, due.plusDays(10).atStartOfDay()));
    }
    @Test void permissionsInheritAndDisabledEmployeesCannotOperate() {
        Employee e = new Employee(); e.role = "USER";
        assertFalse(Rules.canOperate(e));
        e.canOperate = true; assertTrue(Rules.canOperate(e));
        e.canOperate = false; e.role = "ADMIN"; assertTrue(Rules.canOperate(e));
        e.role = "SUPER_ADMIN"; e.id = "LinXiudeng"; assertTrue(Rules.canOperate(e));
        e.enabled = false; assertFalse(Rules.canOperate(e));
    }
}
