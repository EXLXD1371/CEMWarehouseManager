package cn.edu.hgcm.warehouse;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public final class Dto {
    private Dto() {}

    public record EmployeeView(String id, String name, String phone, String role, boolean canOperate,
                               boolean enabled, String avatar) {}
    public record EmployeeInput(@NotBlank @Size(max = 32) String id, @NotBlank @Size(max = 80) String name,
                                @Size(max = 32) String phone, @Size(min = 10, max = 72) String password,
                                @Pattern(regexp = "ADMIN|USER") @NotNull String role,
                                boolean canOperate, boolean enabled) {}
    public record ProfileInput(@NotBlank @Size(max = 80) String name, @Size(max = 32) String phone) {}
    public record PasswordInput(@NotBlank String currentPassword, @NotBlank @Size(min = 10, max = 72) String newPassword) {}
    public record WarehouseView(String id, String name) {}
    public record CategoryView(String id, String warehouseId, String name, String hint) {}
    public record Catalog(List<WarehouseView> warehouses, List<CategoryView> categories) {}
    public record EquipmentInput(@NotBlank @Pattern(regexp = "[0-9]{8}") String id,
                                 @NotBlank @Size(max = 200) String name,
                                 @NotBlank @Pattern(regexp = "[0-9]{4}") String categoryId,
                                 LocalDate purchasedOn, @Size(max = 2000) String remark,
                                 @Pattern(regexp = "AVAILABLE|DAMAGED|INTERNAL|BORROWED") String state) {
        public EquipmentInput(String id, String name, String categoryId, LocalDate purchasedOn, String remark) {
            this(id, name, categoryId, purchasedOn, remark, null);
        }
    }
    public record EquipmentView(String id, String name, String categoryId, LocalDate purchasedOn, String remark,
                                int quantity, boolean archived, boolean available, Long lastLoanId,
                                String state, boolean activeLoan) {}
    public record BorrowerInput(@NotBlank @Size(max = 80) String name,
                                @NotBlank @Size(max = 32) String studentId,
                                @NotBlank @Size(max = 32) String phone,
                                @NotBlank @Size(max = 120) String department) {}
    public record BorrowerView(String name, String studentId, String phone, String department) {}
    public record LoanInput(@NotNull @Valid BorrowerInput borrower, @NotNull LocalDateTime borrowedAt,
                            LocalDate expectedOn, @NotEmpty @Size(max = 100) List<@Pattern(regexp = "[0-9]{8}") String> equipmentIds,
                            boolean checkout) {}
    public record ItemSelection(@NotEmpty @Size(max = 100) List<@NotNull Long> itemIds) {}
    public record ItemView(Long id, String equipmentId, String equipmentName, int quantity, String status,
                           LocalDateTime checkedOutAt, String checkedOutBy, LocalDateTime returnedAt, String returnedBy) {}
    public record LoanView(Long id, BorrowerView borrower, LocalDateTime borrowedAt, LocalDate expectedOn,
                           LocalDateTime createdAt, String createdBy, long pending, long outstanding, long returned,
                           List<ItemView> items) {}
    public record MovementView(String id, Long orderId, Long itemId, String operation,
                               LocalDateTime operatedAt, String operator, String equipmentId, String equipmentName,
                               int quantity, BorrowerView borrower, LocalDateTime borrowedAt, LocalDate expectedOn,
                               LocalDateTime checkedOutAt, String checkedOutBy, LocalDateTime returnedAt,
                               String returnedBy, String status) {}
    public record PageResult<T>(List<T> items, int page, int size, long total) {}
}
