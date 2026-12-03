package io.github.akulebyakin.qopt.api.config;

import static org.assertj.core.api.Assertions.assertThat;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.Paths;

import org.junit.jupiter.api.Test;

class OpenApiConfigTest {

    @Test
    void pathsBecomeRelativeToTheServer() {
        OpenAPI api = new OpenAPI().paths(new Paths()
                .addPathItem("/api/v1/roles", new PathItem())
                .addPathItem("/api/v1/projects/{projectId}", new PathItem())
                .addPathItem("/other", new PathItem())
                .addPathItem("/api/v10/x", new PathItem()));

        OpenApiConfig.stripBasePath(api);

        assertThat(api.getPaths()).containsOnlyKeys("/roles", "/projects/{projectId}", "/other", "/api/v10/x");
    }

    @Test
    void documentWithoutPathsIsLeftAlone() {
        OpenAPI api = new OpenAPI();

        new OpenApiConfig().relativePaths().customise(api);

        assertThat(api.getPaths()).isNull();
    }

    @Test
    void documentHasTheContractServerSchemesAndSharedSchemas() {
        OpenAPI api = new OpenApiConfig().qoptOpenApi();

        assertThat(api.getServers()).extracting(s -> s.getUrl()).containsExactly("/api/v1");
        assertThat(api.getComponents().getSecuritySchemes()).containsOnlyKeys("session", "bearer");
        assertThat(api.getComponents().getSchemas().get("Role").getEnum())
                .containsExactly("DEVELOPER", "TECH_LEAD", "DBA", "ADMINISTRATOR");
        assertThat(api.getSecurity()).hasSize(2);
        assertThat(api.getInfo().getVersion()).isEqualTo("0.10.0");
    }
}
