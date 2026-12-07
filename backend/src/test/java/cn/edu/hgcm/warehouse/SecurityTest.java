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
    @Autowired MockMvc mvc;
    @MockitoBean CoreService core;
    @MockitoBean ExcelService excel;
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
