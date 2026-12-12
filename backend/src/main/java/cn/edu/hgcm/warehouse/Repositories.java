package cn.edu.hgcm.warehouse;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface Employees extends JpaRepository<Employee, String> {
    Optional<Employee> findByPhone(String phone);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from Employee e where e.id = :id")
    Optional<Employee> lock(@Param("id") String id);
}
interface Warehouses extends JpaRepository<Warehouse, String> {}
interface Categories extends JpaRepository<Category, String> {}
interface Equipments extends JpaRepository<Equipment, String> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from Equipment e where e.id = :id")
    Optional<Equipment> lock(@Param("id") String id);
}
interface Departments extends JpaRepository<Department, String> {}
interface TaskPlans extends JpaRepository<TaskPlan, Long> {
    @Query("""
            select t.id as id, t.title as title, t.startsAt as startsAt, t.leader as leader,
                   t.completed as completed, t.revision as revision
            from TaskPlan t
            where locate(:q, t.title) > 0 or locate(:q, t.leader) > 0 or locate(:q, t.location) > 0
            order by t.id desc
            """)
    org.springframework.data.domain.Page<TaskService.Summary> search(@Param("q") String query,
            org.springframework.data.domain.Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from TaskPlan t where t.id = :id")
    Optional<TaskPlan> lock(@Param("id") Long id);
}
interface Borrowers extends JpaRepository<Borrower, Long> {
    Optional<Borrower> findByStudentId(String studentId);
}
interface LoanOrders extends JpaRepository<LoanOrder, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from LoanOrder o where o.id = :id")
    Optional<LoanOrder> lock(@Param("id") Long id);
}
interface LoanItems extends JpaRepository<LoanItem, Long> {
    List<LoanItem> findByOrderIdOrderById(Long orderId);
    boolean existsByEquipmentIdAndCheckedOutAtIsNotNullAndReturnedAtIsNull(String equipmentId);
    List<LoanItem> findByEquipmentIdOrderByIdDesc(String equipmentId);
}
interface LegacyRecords extends JpaRepository<LegacyRecord, Long> {
    Optional<LegacyRecord> findBySourceAndSourceId(String source, String sourceId);
    long countBySource(String source);
    long deleteByBatchId(String batchId);
}
