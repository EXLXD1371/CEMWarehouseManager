package cn.edu.hgcm.warehouse;

import java.time.LocalDate;
import java.time.LocalDateTime;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

public final class Rules {
    private Rules() {}

    public static String normalizeLegacyId(String id) {
        if (id != null && id.matches("[0-9]{7,8}")) {
            return id.length() == 7 ? "0" + id : id;
        }
        throw bad("设备编号必须为七位旧编号或八位编号：" + id);
    }

    public static String status(LocalDateTime checkedOut, LocalDateTime returned, LocalDate due, LocalDateTime now) {
        if (checkedOut == null) return "PENDING";
        LocalDateTime compared = returned == null ? now : returned;
        boolean overdue = due != null && !compared.isBefore(due.plusDays(1).atStartOfDay());
        return returned == null ? (overdue ? "OVERDUE" : "OUTSTANDING") : (overdue ? "RETURNED_LATE" : "RETURNED");
    }

    static boolean manager(Employee employee) {
        return "ADMIN".equals(employee.role) || "SUPER_ADMIN".equals(employee.role);
    }

    static boolean canOperate(Employee employee) {
        return employee.enabled && !employee.deleted && (manager(employee) || employee.canOperate);
    }

    static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }

    static ResponseStatusException forbidden() {
        return new ResponseStatusException(HttpStatus.FORBIDDEN, "没有此操作权限");
    }

    static ResponseStatusException missing() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "记录不存在");
    }
}
