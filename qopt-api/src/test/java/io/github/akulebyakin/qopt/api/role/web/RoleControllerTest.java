package io.github.akulebyakin.qopt.api.role.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import io.github.akulebyakin.qopt.api.role.service.RoleDescription;
import io.github.akulebyakin.qopt.api.role.service.RoleService;
import io.github.akulebyakin.qopt.api.role.web.dto.RoleInfo;
import io.github.akulebyakin.qopt.commons.reference.PlatformRole;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class RoleControllerTest {

    private final RoleService service = mock(RoleService.class);
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new RoleController(service)).build();

    @Test
    void listRolesReturnsTheContractShape() throws Exception {
        when(service.listRoles()).thenReturn(List.of(
                new RoleDescription(PlatformRole.DEVELOPER, "Developer", "Views problems"),
                new RoleDescription(PlatformRole.ADMINISTRATOR, "Administrator", "Manages users")));

        mvc.perform(get("/api/v1/roles").accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].code").value("DEVELOPER"))
                .andExpect(jsonPath("$[0].name").value("Developer"))
                .andExpect(jsonPath("$[0].description").value("Views problems"))
                .andExpect(jsonPath("$[1].code").value("ADMINISTRATOR"));
    }

    @Test
    void onlyJsonIsProduced() throws Exception {
        mvc.perform(get("/api/v1/roles").accept(MediaType.TEXT_HTML)).andExpect(status().isNotAcceptable());
    }

    @Test
    void mapperCopiesEveryField() {
        RoleDescription role = new RoleDescription(PlatformRole.DBA, "DBA", "Registers snapshots");

        assertThat(RoleMapper.toInfo(role)).isEqualTo(new RoleInfo(PlatformRole.DBA, "DBA", "Registers snapshots"));
        assertThat(RoleMapper.toInfos(List.of(role, role))).hasSize(2);
        assertThat(RoleMapper.toInfos(List.of())).isEmpty();
    }
}
