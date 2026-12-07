package cn.edu.hgcm.warehouse;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import java.math.BigDecimal;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.json.JsonMapper;

class LegacyServiceTest {
    CoreService core = spy(new CoreService(mock(Employees.class), mock(Equipments.class), mock(Warehouses.class),
            mock(Categories.class), mock(Borrowers.class), mock(Departments.class), mock(LoanOrders.class),
            mock(LoanItems.class), mock(org.springframework.security.crypto.password.PasswordEncoder.class), java.time.Clock.systemUTC()));
    LegacyRecords records = mock(LegacyRecords.class);
    LegacyService service = new LegacyService(core, records, JsonMapper.builder().build());

    @Test void repeatedImportIsIdempotentAndKeepsOriginalQuantityAndMissingFields() {
        doReturn(new Employee()).when(core).requireSuper();
        LegacyService.LegacyInput input = new LegacyService.LegacyInput("17", Map.of("id", 17, "count", -3),
                "1010101", "missing-admin", null, new BigDecimal("-3"), null, null, null, null);
        var batch = new LegacyService.ImportInput("actual-copy.record", List.of(input));
        when(records.countBySource(batch.source())).thenReturn(1L);
        var result = service.importRecords(batch);
        assertEquals(1, result.inserted()); assertEquals(1, result.anomalies().size());
        ArgumentCaptor<LegacyRecord> captor = ArgumentCaptor.forClass(LegacyRecord.class);
        verify(records).saveAndFlush(captor.capture());
        LegacyRecord row = captor.getValue();
        assertEquals(new BigDecimal("-3"), row.quantity); assertNull(row.operationTime); assertNull(row.borrowerName);
        assertEquals("1010101", row.equipmentOriginal); assertEquals("01010101", row.equipmentMapped);
        assertEquals("missing-admin", row.employeeOriginal); assertNull(row.employeeMapped);
        when(records.findBySourceAndSourceId(batch.source(), "17")).thenReturn(Optional.of(row));
        var repeated = service.importRecords(batch);
        assertEquals(0, repeated.inserted()); assertEquals(1, repeated.skipped());
        verify(records, times(1)).saveAndFlush(any());
        verify(core.equipments, never()).save(any());
        verify(core.items, never()).save(any());
    }

    @Test void changedSourceRecordIsRejectedInsteadOfOverwritten() {
        doReturn(new Employee()).when(core).requireSuper();
        LegacyRecord existing = new LegacyRecord(); existing.rawJson = "{\"count\":1}";
        when(records.findBySourceAndSourceId("source", "1")).thenReturn(Optional.of(existing));
        var input = new LegacyService.LegacyInput("1", Map.of("count", 2), null, null, null, null, null, null, null, null);
        assertThrows(org.springframework.web.server.ResponseStatusException.class,
                () -> service.importRecords(new LegacyService.ImportInput("source", List.of(input))));
        verify(records, never()).saveAndFlush(any());
    }
}
