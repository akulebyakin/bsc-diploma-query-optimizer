package io.github.akulebyakin.qopt.api.contract;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import io.github.akulebyakin.qopt.api.testsupport.AbstractApiIT;
import io.swagger.parser.OpenAPIParser;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.parser.core.models.ParseOptions;
import io.swagger.v3.parser.core.models.SwaggerParseResult;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.openapitools.openapidiff.core.OpenApiCompare;
import org.openapitools.openapidiff.core.model.ChangedOpenApi;
import org.openapitools.openapidiff.core.output.MarkdownRender;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Contract test of ADR 0021: the document springdoc generates from the code ({@code /v3/api-docs}) is compared with
 * the whole {@code docs/api/openapi.yaml} by openapi-diff. Since step B11 no difference at all is allowed: every
 * contract operation is implemented, no operation exists that the contract does not have, and parameters, request and
 * response bodies, response codes and security are the same. Documentation-only metadata (descriptions, summaries,
 * examples) is removed from both documents first ({@link DocumentationMetadata}, ADR 0031): it is written only in the
 * contract file, and the examples are checked against real responses by {@code ApiExamplesIT}. The rendered diff is
 * written to
 * {@code target/contract/openapi-diff.md} (empty when the two agree).
 *
 * <p>The security filter chain is left out ({@code addFilters = false}): {@code /v3/api-docs} is served to signed-in
 * users only, and {@code SecurityIT} checks that a guest is sent to the sign-in.
 */
@SpringBootTest
@AutoConfigureMockMvc(addFilters = false)
class OpenApiContractIT {

    static final Path CONTRACT = Path.of("..", "docs", "api", "openapi.yaml");
    static final Path DIFF_REPORT = Path.of("target", "contract", "openapi-diff.md");

    @Autowired
    MockMvc mvc;

    static OpenAPI contract;

    @DynamicPropertySource
    static void environment(DynamicPropertyRegistry registry) {
        AbstractApiIT.register(registry);
    }

    @BeforeAll
    static void readContract() throws IOException {
        contract = readContractFile();
    }

    @Test
    void servedDocumentIsTheContract() throws Exception {
        String generatedJson = generatedDocument();
        OpenAPI generated = parse(generatedJson);

        ChangedOpenApi diff = OpenApiCompare.fromSpecifications(DocumentationMetadata.strip(readContractFile()),
                DocumentationMetadata.strip(generated));
        String rendered = new MarkdownRender().render(diff);
        Files.createDirectories(DIFF_REPORT.getParent());
        Files.writeString(DIFF_REPORT, rendered);
        Files.writeString(DIFF_REPORT.resolveSibling("generated-openapi.json"), generatedJson);

        assertThat(diff.getNewEndpoints()).as("operations that are not in the contract:%n%s", rendered).isEmpty();
        assertThat(diff.getMissingEndpoints()).as("contract operations that are not implemented:%n%s", rendered)
                .isEmpty();
        assertThat(diff.isUnchanged()).as("difference to docs/api/openapi.yaml:%n%s", rendered).isTrue();
    }

    /**
     * Who may call each operation ({@code x-qopt-roles}): the contract's list is the one the code enforces with
     * {@code @Allowed} and {@code @OpenToGuests}. Compared before the extensions are stripped.
     */
    @Test
    void everyOperationNamesTheRolesTheCodeEnforces() throws Exception {
        Map<String, Object> generated = rolesByOperation(parse(generatedDocument()));
        Map<String, Object> documented = rolesByOperation(readContractFile());

        assertThat(generated).hasSize(31);
        assertThat(documented).isEqualTo(generated);
    }

    static Map<String, Object> rolesByOperation(OpenAPI api) {
        Map<String, Object> roles = new java.util.TreeMap<>();
        api.getPaths().values().forEach(item -> item.readOperations().forEach(operation -> roles.put(
                operation.getOperationId(), operation.getExtensions() == null ? null
                        : operation.getExtensions().get("x-qopt-roles"))));
        return roles;
    }

    /** A text or an example that only the contract has is documentation, not a difference. */
    @Test
    void documentationOnlyMetadataIsNotADifference() throws Exception {
        OpenAPI documented = readContractFile();
        documented.getPaths().get("/roles").getGet().description("Another text").summary("Another summary");
        documented.getComponents().getSchemas().get("RoleInfo").description("Another schema text");

        ChangedOpenApi diff = OpenApiCompare.fromSpecifications(DocumentationMetadata.strip(readContractFile()),
                DocumentationMetadata.strip(documented));

        assertThat(diff.isUnchanged()).as(new MarkdownRender().render(diff)).isTrue();
    }

    /** Stripping keeps what clients depend on: a removed response property is still reported. */
    @Test
    void aStructuralDifferenceSurvivesTheStripping() throws Exception {
        OpenAPI changed = readContractFile();
        changed.getComponents().getSchemas().get("ConnectionStatus").getProperties().remove("queries");

        ChangedOpenApi diff = OpenApiCompare.fromSpecifications(DocumentationMetadata.strip(readContractFile()),
                DocumentationMetadata.strip(changed));

        assertThat(diff.isUnchanged()).isFalse();
    }

    /** The comparison is not vacuous: a changed response code of an implemented operation is reported. */
    @Test
    void aDeviationFromTheContractIsDetected() throws Exception {
        String changed = generatedDocument().replace("\"200\"", "\"201\"");
        OpenAPI reducedContract = readContractFile();
        reducedContract.getPaths().keySet().retainAll(Set.of("/roles"));

        ChangedOpenApi diff = OpenApiCompare.fromSpecifications(reducedContract, parse(changed));

        assertThat(diff.isUnchanged()).isFalse();
        assertThat(new MarkdownRender().render(diff)).contains("/roles");
    }

    @Test
    void generatedDocumentHasTheShapeOfTheContract() throws Exception {
        OpenAPI generated = parse(generatedDocument());

        assertThat(generated.getOpenapi()).startsWith("3.1");
        assertThat(generated.getServers()).extracting(s -> s.getUrl()).containsExactly("/api/v1");
        assertThat(generated.getComponents().getSecuritySchemes()).containsOnlyKeys("session", "bearer");
        assertThat(generated.getPaths()).containsKey("/roles");
        assertThat(generated.getComponents().getSchemas()).containsKeys("Role", "RoleInfo");
        assertThat(generated.getComponents().getSchemas().get("RoleInfo").getRequired())
                .containsExactlyInAnyOrder("code", "name", "description");
    }

    @Test
    void everyContractOperationIsImplementedWithItsOperationId() throws Exception {
        Set<String> implemented = operations(parse(generatedDocument()));
        Set<String> all = operations(contract);

        assertThat(all).hasSize(31);
        assertThat(implemented).isEqualTo(all);
    }

    @Test
    void swaggerUiIsServed() throws Exception {
        mvc.perform(get("/swagger-ui/index.html")).andExpect(status().isOk());
        mvc.perform(get("/swagger-ui.html")).andExpect(status().is3xxRedirection());
    }

    /** Swagger UI shows the reviewed contract first and the generated document second (ADR 0031). */
    @Test
    void swaggerUiShowsTheContractFile() throws Exception {
        String config = mvc.perform(get("/v3/api-docs/swagger-config")).andExpect(status().isOk()).andReturn()
                .getResponse().getContentAsString();
        assertThat(config).contains("/api-docs/openapi.yaml", "/v3/api-docs");
        String initializer = mvc.perform(get("/swagger-ui/swagger-initializer.js")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(initializer).as("Try it out sends the CSRF token").contains("X-XSRF-TOKEN");
        String served = mvc.perform(get("/api-docs/openapi.yaml")).andExpect(status().isOk()).andReturn()
                .getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        assertThat(served).isEqualTo(Files.readString(CONTRACT));
    }

    /** The contract read from its file, so that relative references (examples) resolve. */
    static OpenAPI readContractFile() {
        ParseOptions options = new ParseOptions();
        options.setResolve(true);
        SwaggerParseResult result = new OpenAPIParser().readLocation(CONTRACT.toAbsolutePath().toUri().toString(),
                null, options);
        assertThat(result.getOpenAPI()).as("parse errors: %s", result.getMessages()).isNotNull();
        assertThat(result.getMessages()).as("messages of the parser").isEmpty();
        return result.getOpenAPI();
    }

    private String generatedDocument() throws Exception {
        return mvc.perform(get("/v3/api-docs")).andExpect(status().isOk()).andReturn().getResponse()
                .getContentAsString();
    }

    /** {@code "METHOD /path operationId"} of every operation. */
    static Set<String> operations(OpenAPI api) {
        Set<String> operations = new TreeSet<>();
        for (Map.Entry<String, PathItem> path : api.getPaths().entrySet()) {
            path.getValue().readOperationsMap().forEach((method, operation) ->
                    operations.add(method + " " + path.getKey() + " " + operation.getOperationId()));
        }
        return operations;
    }

    static OpenAPI parse(String document) {
        ParseOptions options = new ParseOptions();
        options.setResolve(true);
        SwaggerParseResult result = new OpenAPIParser().readContents(document, null, options);
        assertThat(result.getOpenAPI()).as("parse errors: %s", result.getMessages()).isNotNull();
        return result.getOpenAPI();
    }
}
