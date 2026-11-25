package io.github.akulebyakin.qopt.api.contract;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import io.github.akulebyakin.qopt.api.testsupport.ApiDatabase;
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
 * {@code docs/api/openapi.yaml} by openapi-diff. Until every operation exists, the contract is first reduced to the
 * paths the service implements; the test fails on any difference in those paths (operations, parameters, request and
 * response bodies, response codes, security) and on any path the contract does not have. The operations still missing
 * are written to {@code target/contract/missing-operations.txt} and the test output; step B11 switches the test to
 * "no difference at all".
 *
 * <p>The security filter chain is left out ({@code addFilters = false}): until step B7 the interim chain refuses
 * {@code /v3/api-docs} like every other path; {@code SecurityIT} checks that.
 */
@SpringBootTest
@AutoConfigureMockMvc(addFilters = false)
class OpenApiContractIT {

    static final Path CONTRACT = Path.of("..", "docs", "api", "openapi.yaml");
    static final Path MISSING_REPORT = Path.of("target", "contract", "missing-operations.txt");
    static final Path DIFF_REPORT = Path.of("target", "contract", "openapi-diff.md");

    @Autowired
    MockMvc mvc;

    static OpenAPI contract;

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", ApiDatabase::jdbcUrl);
        registry.add("spring.datasource.username", () -> ApiDatabase.API_USER);
        registry.add("spring.datasource.password", () -> ApiDatabase.API_PASSWORD);
    }

    @BeforeAll
    static void readContract() throws IOException {
        contract = parse(Files.readString(CONTRACT));
    }

    @Test
    void implementedPathsMatchTheContract() throws Exception {
        String generatedJson = generatedDocument();
        OpenAPI generated = parse(generatedJson);
        OpenAPI reducedContract = parse(Files.readString(CONTRACT));
        reducedContract.getPaths().keySet().retainAll(generated.getPaths().keySet());

        ChangedOpenApi diff = OpenApiCompare.fromSpecifications(reducedContract, generated);
        String rendered = new MarkdownRender().render(diff);
        Files.createDirectories(DIFF_REPORT.getParent());
        Files.writeString(DIFF_REPORT, rendered);
        Files.writeString(DIFF_REPORT.resolveSibling("generated-openapi.json"), generatedJson);

        assertThat(diff.getNewEndpoints()).as("operations that are not in the contract:%n%s", rendered).isEmpty();
        assertThat(diff.getMissingEndpoints()).as("contract operations of implemented paths that are missing:%n%s",
                rendered).isEmpty();
        assertThat(diff.isUnchanged()).as("difference to docs/api/openapi.yaml:%n%s", rendered).isTrue();
    }

    /** The comparison is not vacuous: a changed response code of an implemented operation is reported. */
    @Test
    void aDeviationFromTheContractIsDetected() throws Exception {
        String changed = generatedDocument().replace("\"200\"", "\"201\"");
        OpenAPI reducedContract = parse(Files.readString(CONTRACT));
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
    void listsTheContractOperationsThatAreNotImplementedYet() throws Exception {
        Set<String> implemented = operations(parse(generatedDocument()));
        Set<String> all = operations(contract);
        Set<String> missing = new TreeSet<>(all);
        missing.removeAll(implemented);

        List<String> report = new ArrayList<>();
        report.add("# Operations of docs/api/openapi.yaml not implemented by qopt-api (" + missing.size() + " of "
                + all.size() + ")");
        report.addAll(missing);
        Files.createDirectories(MISSING_REPORT.getParent());
        Files.write(MISSING_REPORT, report);
        System.out.println(String.join(System.lineSeparator(), report));

        assertThat(implemented).contains("GET /roles listRoles");
        assertThat(all).containsAll(implemented);
    }

    @Test
    void swaggerUiIsServed() throws Exception {
        mvc.perform(get("/swagger-ui/index.html")).andExpect(status().isOk());
        mvc.perform(get("/swagger-ui.html")).andExpect(status().is3xxRedirection());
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
