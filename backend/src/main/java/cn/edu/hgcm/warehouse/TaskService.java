package cn.edu.hgcm.warehouse;

import static cn.edu.hgcm.warehouse.Rules.*;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.LocalDateTime;
import java.util.*;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

@Service
@Transactional(isolation = Isolation.READ_COMMITTED)
class TaskService {
    interface Summary {
        Long getId();
        String getTitle();
        LocalDateTime getStartsAt();
        String getLeader();
        boolean getCompleted();
        long getRevision();
    }

    record Person(@NotBlank @Size(max = 80) String name, @NotBlank @Size(max = 64) String phone) {}
    record Live(@NotNull @Min(0) @Max(999) Integer roaming, @NotNull @Min(0) @Max(999) Integer fixed,
                @NotNull @Size(max = 300) String special) {}
    record Position(@NotBlank @Size(max = 80) String name, @NotNull @Size(max = 500) String duty,
                    @NotNull @Size(max = 100) List<@NotNull @Pattern(regexp = "[0-9]{8}") String> equipmentIds,
                    @NotNull @Size(max = 120) String storage, @NotNull @Size(max = 80) String owner) {}
    record Group(@NotBlank @Pattern(regexp = "图片|视频|直播") String kind, @Size(max = 120) String deadline,
                 @Valid Live live, @NotNull @Size(max = 100) List<@NotNull @Valid Position> positions) {}
    record Activity(@NotBlank @Size(max = 200) String title, @NotBlank @Pattern(regexp = "院级|校级|市级|省级") String level,
                    @NotNull LocalDateTime startsAt, @NotBlank @Size(max = 200) String location,
                    @NotNull @Valid Person leader, @NotNull @Size(max = 200) List<@NotNull @Valid Person> participants,
                    @NotEmpty @Size(max = 3) List<@NotNull @Valid Group> groups) {}
    record Selection(@NotNull @Pattern(regexp = "[0-9]{8}") String id, @Size(max = 2000) String remark) {}
    record Input(Long revision, @NotNull @Valid Activity activity,
                 @NotNull @Size(max = 500) List<@NotNull @Valid Selection> assets) {}
    record Asset(String id, String name, String remark) {}
    record Details(Activity activity, List<Asset> assets) {}
    record Completion(@NotNull Long revision, @NotNull Boolean completed) {}
    record View(Long id, long revision, boolean completed, String createdBy, LocalDateTime createdAt, Details details) {}

    private final CoreService core;
    private final TaskPlans plans;
    private final JsonMapper mapper;

    TaskService(CoreService core, TaskPlans plans, JsonMapper mapper) {
        this.core = core;
        this.plans = plans;
        this.mapper = mapper;
    }

    public Dto.PageResult<Summary> list(String query, int page) {
        core.current(false);
        if (page < 1) throw bad("页码无效");
        var result = plans.search(query.strip(), PageRequest.of(page - 1, 20));
        return new Dto.PageResult<>(result.getContent(), page, result.getSize(), result.getTotalElements());
    }

    public View get(Long id) {
        core.current(false);
        return view(plans.findById(id).orElseThrow(Rules::missing));
    }

    private View view(TaskPlan plan) {
        return new View(plan.id, plan.revision, plan.completed, core.employeeLabel(plan.createdBy), plan.createdAt,
                mapper.readValue(plan.details, Details.class));
    }

    public Completion complete(Long id, Completion input) {
        core.requireOperator();
        TaskPlan plan = lockCurrent(id, input.revision());
        plan.completed = input.completed();
        plans.flush();
        return new Completion(plan.revision, plan.completed);
    }

    private TaskPlan lockCurrent(Long id, Long revision) {
        var plan = plans.lock(id).orElseThrow(Rules::missing);
        if (!Objects.equals(revision, plan.revision)) throw conflict("任务已被修改，请刷新后核对");
        return plan;
    }

    public View save(Long id, Input input) {
        Employee actor = core.requireOperator();
        TaskPlan plan = id == null ? new TaskPlan() : lockCurrent(id, input.revision());
        Map<String, String> names = new HashMap<>();
        if (id == null) {
            plan.createdBy = actor.id;
            plan.createdAt = core.now();
        } else {
            // Retain the original names even if the asset was later recoded or retired.
            for (Asset asset : mapper.readValue(plan.details, Details.class).assets()) {
                names.put(asset.id(), asset.name());
            }
        }
        Set<String> ids = new TreeSet<>();
        for (Selection asset : input.assets()) {
            if (!ids.add(asset.id())) throw bad("设备清单中有重复编号");
        }
        Activity activity = input.activity();
        Set<String> kinds = new LinkedHashSet<>();
        for (Group group : activity.groups()) {
            if (!kinds.add(group.kind())) throw bad("活动类型不能重复");
            if ("直播".equals(group.kind())) {
                if (group.live() == null || group.deadline() != null) throw bad("请检查直播机位数量");
            } else if (group.live() != null || CoreService.blankToNull(group.deadline()) == null) {
                throw bad("请填写" + group.kind() + "时效");
            }
            for (Position position : group.positions()) {
                var used = position.equipmentIds();
                if (!ids.containsAll(used) || new HashSet<>(used).size() != used.size()) {
                    throw bad("机位设备必须来自本任务清单，且同一机位不能重复添加");
                }
            }
        }
        for (String code : ids) {
            if (names.containsKey(code)) continue;
            names.put(code, core.availableEquipmentName(code));
        }
        List<Asset> assets = input.assets().stream()
                .map(a -> new Asset(a.id(), names.get(a.id()), a.remark())).toList();
        plan.title = activity.title();
        plan.startsAt = activity.startsAt();
        plan.location = activity.location();
        plan.leader = activity.leader().name();
        plan.kinds = String.join("、", kinds);
        plan.assetCount = assets.size();
        plan.details = mapper.writeValueAsString(new Details(activity, assets));
        return view(plans.saveAndFlush(plan));
    }
}
