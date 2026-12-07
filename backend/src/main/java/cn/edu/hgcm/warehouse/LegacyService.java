package cn.edu.hgcm.warehouse;

import static cn.edu.hgcm.warehouse.Rules.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.util.*;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

@Service
@Transactional
class LegacyService {
    record LegacyInput(@NotBlank @Size(max = 64) String sourceId,
                       @NotNull Map<String, Object> raw,
                       @Size(max = 64) String equipmentOriginal, @Size(max = 64) String employeeOriginal,
                       @Size(max = 32) String employeeMapped,
                       @Digits(integer = 16, fraction = 4) BigDecimal quantity,
                       @Size(max = 80) String operationTime, @Size(max = 80) String borrowerName,
                       @Size(max = 32) String borrowerPhone, String remark) {}
    record ImportInput(@NotBlank @Size(max = 120) String source, @NotEmpty @Size(max = 10000) List<@Valid LegacyInput> records) {}
    record Report(String batchId, int submitted, int inserted, int skipped, long sourceTotal, List<String> anomalies) {}
    record HistoryView(Long id, String source, String sourceId, String batchId, String rawJson,
                       String equipmentOriginal, String equipmentMapped, String employeeOriginal, String employeeMapped,
                       BigDecimal quantity, String operationTime, String borrowerName, String borrowerPhone, String remark) {}
    private final CoreService core;
    private final LegacyRecords records;
    private final JsonMapper mapper;

    LegacyService(CoreService core, LegacyRecords records, JsonMapper mapper) {
        this.core = core;
        this.records = records;
        this.mapper = mapper;
    }

    public Report importRecords(ImportInput input) {
        core.requireSuper();
        String batch = UUID.randomUUID().toString();
        int inserted = 0, skipped = 0;
        List<String> anomalies = new ArrayList<>();
        for (LegacyInput row : input.records()) {
            String raw = mapper.writeValueAsString(row.raw());
            Optional<LegacyRecord> old = records.findBySourceAndSourceId(input.source(), row.sourceId());
            if (old.isPresent()) {
                if (!mapper.readTree(old.get().rawJson).equals(mapper.readTree(raw))) throw conflict("来源记录已变化，禁止静默覆盖：" + row.sourceId());
                skipped++;
                continue;
            }
            LegacyRecord record = new LegacyRecord();
            record.source = input.source();
            record.sourceId = row.sourceId();
            record.batchId = batch;
            record.rawJson = raw;
            record.equipmentOriginal = row.equipmentOriginal();
            if (row.equipmentOriginal() != null) {
                try {
                    record.equipmentMapped = normalizeLegacyId(row.equipmentOriginal());
                    if (!core.equipments.existsById(record.equipmentMapped)) anomalies.add(row.sourceId() + "：设备引用缺失 " + record.equipmentMapped);
                } catch (RuntimeException exception) {
                    anomalies.add(row.sourceId() + "：异常设备编号 " + row.equipmentOriginal());
                }
            }
            record.employeeOriginal = row.employeeOriginal();
            record.employeeMapped = row.employeeMapped();
            if (row.employeeMapped() != null && !core.employees.existsById(row.employeeMapped())) anomalies.add(row.sourceId() + "：员工引用缺失 " + row.employeeMapped());
            record.quantity = row.quantity();
            record.operationTime = row.operationTime();
            record.borrowerName = row.borrowerName();
            record.borrowerPhone = row.borrowerPhone();
            record.remark = row.remark();
            records.saveAndFlush(record);
            inserted++;
        }
        return new Report(batch, input.records().size(), inserted, skipped, records.countBySource(input.source()), anomalies);
    }

    public Dto.PageResult<HistoryView> history(String query, int page, int size) {
        core.requireManager();
        return CoreService.page(records.findAll(Sort.by(Sort.Direction.DESC, "id")).stream()
                .filter(r -> (r.source + r.sourceId + Objects.toString(r.equipmentOriginal, "") + Objects.toString(r.borrowerName, "")).contains(query))
                .map(r -> new HistoryView(r.id, r.source, r.sourceId, r.batchId, r.rawJson, r.equipmentOriginal,
                        r.equipmentMapped, r.employeeOriginal, r.employeeMapped, r.quantity, r.operationTime, r.borrowerName, r.borrowerPhone, r.remark)).toList(), page, size);
    }

    public long rollback(String batchId) {
        core.requireSuper();
        try { UUID.fromString(batchId); } catch (IllegalArgumentException e) { throw bad("无效的迁移批次号"); }
        return records.deleteByBatchId(batchId);
    }
}
