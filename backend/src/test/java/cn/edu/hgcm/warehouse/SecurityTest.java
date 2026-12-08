package cn.edu.hgcm.warehouse;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(ApiController.class)
@Import(SecurityConfig.class)
class SecurityTest {
    @Test void deletedAccountsCannotLoginByIdOrPhone() {
        Employee employee = new Employee(); employee.id = "001234"; employee.phone = "13800000000";
        employee.role = "USER"; employee.passwordHash = "unused"; employee.deleted = true;
        org.mockito.Mockito.when(employees.findById(employee.id)).thenReturn(java.util.Optional.of(employee));
        org.mockito.Mockito.when(employees.findByPhone(employee.phone)).thenReturn(java.util.Optional.of(employee));
        var users = new SecurityConfig().users(employees);
        org.junit.jupiter.api.Assertions.assertFalse(users.loadUserByUsername(employee.id).isEnabled());
        org.junit.jupiter.api.Assertions.assertFalse(users.loadUserByUsername(employee.phone).isEnabled());
    }
    @Test void employeeDeletionRequiresAuthenticationAndCsrf() throws Exception {
        mvc.perform(delete("/api/employees/001234").with(csrf())).andExpect(status().isUnauthorized());
        mvc.perform(delete("/api/employees/001234").with(user("LinXiudeng"))).andExpect(status().isForbidden());
        org.mockito.Mockito.verify(core, org.mockito.Mockito.never()).deleteEmployee(org.mockito.ArgumentMatchers.anyString());
        mvc.perform(delete("/api/employees/001234").with(user("LinXiudeng")).with(csrf())).andExpect(status().isNoContent());
        org.mockito.Mockito.verify(core).deleteEmployee("001234");
    }
    @Autowired MockMvc mvc;
    @MockitoBean CoreService core;
    @MockitoBean ExcelService excel;
    @MockitoBean EmployeeExcelService employeeExcel;
    @MockitoBean MovementService movements;
    @MockitoBean AvatarService avatars;
    @MockitoBean Employees employees;

    @Test void anonymousCannotReadEquipment() throws Exception {
        mvc.perform(get("/api/equipment")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/history")).andExpect(status().isUnauthorized());
    }
    @Test void legacyImportAndRollbackEndpointsAreRemoved() throws Exception {
        mvc.perform(post("/api/history/import").with(user("LinXiudeng")).with(csrf())
                .contentType("application/json").content("{}"))
                .andExpect(status().isNotFound());
        mvc.perform(delete("/api/history/batches/old-batch").with(user("LinXiudeng")).with(csrf()))
                .andExpect(status().isNotFound());
    }
    @Test void unsafeRequestsRequireCsrf() throws Exception {
        mvc.perform(multipart("/api/employees/import").file("file", new byte[]{1}).param("initialPassword", "test-password")
                .with(user("LinXiudeng"))).andExpect(status().isForbidden());
        mvc.perform(get("/api/employees/template")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/equipment/01010101/archive").with(user("LinXiudeng")))
                .andExpect(status().isForbidden());
    }
    @Test void csrfEndpointIsAvailableBeforeLogin() throws Exception {
        mvc.perform(get("/api/auth/csrf")).andExpect(status().isOk()).andExpect(jsonPath("$.token").isNotEmpty());
    }
    @Test void profileCannotAcceptPrivilegeFields() throws Exception {
        mvc.perform(put("/api/profile").with(user("student")).with(csrf()).contentType("application/json")
                .content("{\"name\":\"名字\",\"phone\":null,\"role\":\"SUPER_ADMIN\",\"canOperate\":true}"))
                .andExpect(status().isBadRequest());
    }
}
