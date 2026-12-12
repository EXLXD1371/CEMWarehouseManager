package cn.edu.hgcm.warehouse;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "employee")
class Employee {
    @Id @Column(length = 32) String id;
    @Column(length = 80, nullable = false) String name;
    @Column(length = 32, unique = true) String phone;
    @Column(length = 100, nullable = false) String passwordHash;
    @Column(length = 16, nullable = false) String role;
    boolean canOperate;
    boolean enabled = true;
    @Column(nullable = false) boolean deleted;
    @Column(length = 100) String avatar;
}

@Entity
class Warehouse {
    @Id @Column(length = 2) String id;
    @Column(length = 80) String name;
}

@Entity
class Category {
    @Id @Column(length = 4) String id;
    @Column(length = 2) String warehouseId;
    @Column(length = 80) String name;
    @Column(length = 1000) String hint;
}

@Entity
class Equipment {
    @Id @Column(length = 8) String id;
    @Column(length = 200) String name;
    @Column(length = 4) String categoryId;
    LocalDate purchasedOn;
    @Column(length = 2000) String remark;
    boolean archived;
    boolean deleted;
    @Column(length = 16, nullable = false) String state = "AVAILABLE";
}

@Entity
class Department {
    @Id @Column(length = 120) String name;
}

@Entity
class Borrower {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) Long id;
    @Column(length = 32, unique = true) String studentId;
    @Column(length = 80) String name;
    @Column(length = 32) String phone;
    @Column(length = 120) String department;
}

@Entity
@Table(name = "task_plan")
class TaskPlan {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) Long id;
    @Column(length = 200) String title;
    LocalDateTime startsAt;
    @Column(length = 200) String location;
    @Column(length = 80) String leader;
    @Column(length = 32) String kinds;
    int assetCount;
    boolean completed;
    @Column(columnDefinition = "LONGTEXT") String details;
    LocalDateTime createdAt;
    @Column(length = 32) String createdBy;
    @Version long revision;
}

@Entity
@Table(name = "loan_order")
class LoanOrder {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) Long id;
    @Column(length = 80) String borrowerName;
    @Column(length = 32) String borrowerStudentId;
    @Column(length = 32) String borrowerPhone;
    @Column(length = 120) String borrowerDepartment;
    LocalDateTime borrowedAt;
    LocalDate expectedOn;
    LocalDateTime createdAt;
    @Column(length = 32) String createdBy;
}

@Entity
@Table(name = "loan_item")
class LoanItem {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) Long id;
    Long orderId;
    @Column(length = 8) String equipmentId;
    @Column(length = 8) String equipmentCodeSnapshot;
    @Column(length = 200) String equipmentNameSnapshot;
    LocalDateTime checkedOutAt;
    @Column(length = 32) String checkedOutBy;
    LocalDateTime returnedAt;
    @Column(length = 32) String returnedBy;
}

@Entity
@Table(name = "legacy_record")
class LegacyRecord {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) Long id;
    @Column(length = 120) String source;
    @Column(length = 64) String sourceId;
    @Column(length = 36) String batchId;
    @Column(columnDefinition = "LONGTEXT") String rawJson;
    @Column(length = 64) String equipmentOriginal;
    @Column(length = 8) String equipmentMapped;
    @Column(length = 64) String employeeOriginal;
    @Column(length = 32) String employeeMapped;
    @Column(precision = 20, scale = 4) BigDecimal quantity;
    @Column(length = 80) String operationTime;
    @Column(length = 80) String borrowerName;
    @Column(length = 32) String borrowerPhone;
    @Column(columnDefinition = "TEXT") String remark;
}
