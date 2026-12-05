package io.github.akulebyakin.qopt.api.config;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import io.github.akulebyakin.qopt.api.ApiPaths;
import io.github.akulebyakin.qopt.commons.reference.PlatformRole;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.Paths;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;

import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The document springdoc publishes at {@code /v3/api-docs} (ADR 0021). It has the shape of
 * {@code docs/api/openapi.yaml}: server {@code /api/v1} and paths relative to it, the {@code session} and
 * {@code bearer} security schemes, both required by default, and the shared schema {@code Role} (the codes of
 * {@link PlatformRole}). {@code OpenApiContractIT} compares the two documents.
 */
@Configuration(proxyBeanMethods = false)
public class OpenApiConfig {

    static final String BASE_PATH = ApiPaths.V1;

    static final String SESSION_SCHEME = "session";
    static final String BEARER_SCHEME = "bearer";

    @Bean
    OpenAPI qoptOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("Query Optimizer Platform - web API")
                        .version("0.10.0")
                        .summary("JSON API used by the single page application (qopt-web).")
                        .description("Generated from the code of qopt-api. The reviewed contract is "
                                + "docs/api/openapi.yaml; OpenApiContractIT compares both."))
                .servers(List.of(new Server().url(BASE_PATH).description("Same origin as the single page application")))
                .components(new Components()
                        .addSchemas("Role", new StringSchema()._enum(Arrays.stream(PlatformRole.values())
                                .map(Enum::name).toList()))
                        .addSecuritySchemes(SESSION_SCHEME, new SecurityScheme()
                                .type(SecurityScheme.Type.APIKEY)
                                .in(SecurityScheme.In.COOKIE)
                                .name("SESSION")
                                .description("Session cookie (HttpOnly, Secure, SameSite=Lax) set after the Keycloak "
                                        + "sign-in (ADR 0019)."))
                        .addSecuritySchemes(BEARER_SCHEME, new SecurityScheme()
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")
                                .description("Access token issued by Keycloak (realm `qopt`, client `qopt-scripts`) "
                                        + "for experiment scripts.")))
                .security(List.of(new SecurityRequirement().addList(SESSION_SCHEME),
                        new SecurityRequirement().addList(BEARER_SCHEME)));
    }

    /** Paths relative to the server {@value #BASE_PATH}, as in the contract ({@code /roles}, not {@code /api/v1/roles}). */
    @Bean
    OpenApiCustomizer relativePaths() {
        return OpenApiConfig::stripBasePath;
    }

    static void stripBasePath(OpenAPI openApi) {
        if (openApi.getPaths() == null) {
            return;
        }
        Map<String, PathItem> relative = new LinkedHashMap<>();
        openApi.getPaths().forEach((path, item) -> relative.put(
                path.startsWith(BASE_PATH + "/") ? path.substring(BASE_PATH.length()) : path, item));
        Paths paths = new Paths();
        paths.putAll(relative);
        openApi.setPaths(paths);
    }
}
