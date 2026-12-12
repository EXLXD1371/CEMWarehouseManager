package cn.edu.hgcm.warehouse;

import static cn.edu.hgcm.warehouse.TaskService.*;

import jakarta.validation.Valid;
import java.io.IOException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/tasks")
class TaskController {
    private final TaskService tasks;

    TaskController(TaskService tasks) {
        this.tasks = tasks;
    }

    @GetMapping
    Dto.PageResult<Summary> list(@RequestParam(defaultValue = "") String query,
                                 @RequestParam(defaultValue = "1") int page) {
        return tasks.list(query, page);
    }

    @GetMapping("/{id}")
    View detail(@PathVariable Long id) {
        return tasks.get(id);
    }

    @PostMapping
    View create(@Valid @RequestBody Input input) {
        return tasks.save(null, input);
    }

    @PutMapping("/{id}")
    View update(@PathVariable Long id, @Valid @RequestBody Input input) {
        return tasks.save(id, input);
    }

    @PutMapping("/{id}/completion")
    Completion complete(@PathVariable Long id, @Valid @RequestBody Completion input) {
        return tasks.complete(id, input);
    }

    @GetMapping("/{id}/export")
    ResponseEntity<byte[]> export(@PathVariable Long id, @RequestParam(defaultValue = "true") boolean includeAssets,
                                  @RequestParam long revision) throws IOException {
        View task = tasks.get(id);
        if (task.revision() != revision) throw Rules.conflict("任务已被修改，请刷新后核对");
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=task-" + id + ".xlsx")
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(TaskWorkbook.export(task, includeAssets));
    }
}
