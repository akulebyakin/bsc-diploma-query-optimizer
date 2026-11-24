package io.github.akulebyakin.qopt.platform.contract;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

import io.github.akulebyakin.qopt.platform.analysis.AnalysisRepository;
import io.github.akulebyakin.qopt.platform.analysis.AnalysisService;
import io.github.akulebyakin.qopt.platform.analysis.ProblemBrowser;
import io.github.akulebyakin.qopt.platform.ingest.IngestConfig;
import io.github.akulebyakin.qopt.platform.ingest.IngestRepository;
import io.github.akulebyakin.qopt.platform.project.Project;
import io.github.akulebyakin.qopt.platform.project.ProjectService;
import io.github.akulebyakin.qopt.platform.project.RegisteredProject;
import io.github.akulebyakin.qopt.platform.security.TestPlatformUsers;
import io.github.akulebyakin.qopt.platform.security.UserAdminService;
import io.github.akulebyakin.qopt.platform.security.WebSliceSupport;
import io.github.akulebyakin.qopt.platform.verification.SnapshotService;
import io.github.akulebyakin.qopt.platform.verification.VerificationService;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import org.springframework.web.util.pattern.PathPattern;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

import tools.jackson.databind.json.JsonMapper;

/**
 * The backend against the API contract {@code docs/api/openapi.yaml} (issue #120). The contract is the draft JSON API
 * of the single page application; it says itself that the platform does not implement it yet (ADR 0011), and the SPA
 * half of the contract test checks the mock API. This test keeps the backend honest about that state:
 * <ul>
 *   <li>every backend endpoint under {@code /api/v1} is either an operation of the contract or a machine API listed in
 *   {@link #OUTSIDE_CONTRACT} with its reason;</li>
 *   <li>every contract operation that the backend serves is called, its JSON answer is validated against the
 *   response schema, and the operations that do not conform must be exactly the known gaps in {@link #KNOWN_GAPS}.
 *   When the JSON API is implemented, an operation that starts to conform fails this test until it is removed
 *   from the list (a ratchet), and a new non-conforming endpoint fails it at once.</li>
 * </ul>
 * The report of every run is written to {@code target/contract/backend-contract.md}.
 */
// "test-admin-password" is a test-only value, not a real credential
@WebMvcTest(properties = {"qopt.admin.user=admin@example.org", "qopt.admin.password=test-admin-password"})
@Import({WebSliceSupport.class, IngestConfig.class})
class OpenApiContractTest {

    private static final String BASE = "/api/v1";

    /** Backend endpoints that are not part of the SPA contract, with the reason. */
    private static final Map<String, String> OUTSIDE_CONTRACT = Map.of(
            "POST /ingest/batches", "collector protocol (qopt-protocol, README), not the SPA API",
            "POST /projects/{projectId}/analysis", "administrator script API for experiments",
            "GET /projects/{projectId}/analysis", "administrator script API for experiments",
            "GET /projects/{projectId}/recommendations", "administrator script API for experiments");

    /** Contract operations the backend serves with a different shape today, with the reason. */
    private static final Map<String, String> KNOWN_GAPS = Map.of(
            "POST /projects", "administrator API from US7.1 answers {id, name, createdAt, token}; the contract's "
                    + "RegisteredProject {project, accessKey, settings} comes with the SPA JSON API (ADR 0011)",
            "GET /projects/{projectId}/problems", "administrator API answers a plain array of analysis problems; "
                    + "the contract's ProblemList {items, hasQueries, fullScanSkipped} comes with the SPA JSON API");

    private static Map<String, Object> contract;

    @BeforeAll
    @SuppressWarnings("unchecked")
    static void loadContract() throws IOException {
        Path file = Path.of("..", "docs", "api", "openapi.yaml");
        try (InputStream in = Files.newInputStream(file)) {
            contract = (Map<String, Object>) new Yaml(new SafeConstructor(new LoaderOptions())).load(in);
        }
    }

    @Autowired
    MockMvc mvc;

    @Autowired
    JsonMapper json;

    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    RequestMappingHandlerMapping mappings;

    @MockitoBean
    ProjectService projects;

    @MockitoBean
    IngestRepository ingestRepository;

    @MockitoBean
    SnapshotService snapshotService;

    @MockitoBean
    UserAdminService userAdminService;

    @MockitoBean
    VerificationService verificationService;

    @MockitoBean
    AnalysisService analysisService;

    @MockitoBean
    AnalysisRepository analysisRepository;

    @MockitoBean
    ProblemBrowser problemBrowser;

    /** "METHOD /path" of the contract, with the path parameter names of the contract. */
    @SuppressWarnings("unchecked")
    private static Set<String> contractOperations() {
        Set<String> ops = new TreeSet<>();
        ((Map<String, Map<String, Object>>) contract.get("paths")).forEach((path, item) -> item.keySet().stream()
                .filter(k -> Set.of("get", "post", "put", "patch", "delete").contains(k))
                .forEach(m -> ops.add(m.toUpperCase() + " " + path)));
        return ops;
    }

    /** Backend endpoints under /api/v1 as "METHOD /path" with the parameter names normalised to {*}. */
    private Set<String> backendOperations() {
        Set<String> ops = new TreeSet<>();
        for (RequestMappingInfo info : mappings.getHandlerMethods().keySet()) {
            for (PathPattern p : info.getPathPatternsCondition().getPatterns()) {
                String path = p.getPatternString();
                if (path.startsWith(BASE + "/")) {
                    info.getMethodsCondition().getMethods()
                            .forEach(m -> ops.add(m.name() + " " + path.substring(BASE.length())));
                }
            }
        }
        return ops;
    }

    private static String shape(String op) {
        return op.replaceAll("\\{[^}]+}", "{*}");
    }

    @Test
    void everyBackendApiEndpointIsInTheContractOrListedAsOutsideIt() {
        Set<String> contractShapes = new TreeSet<>(contractOperations().stream().map(OpenApiContractTest::shape)
                .toList());
        Set<String> outside = new TreeSet<>(OUTSIDE_CONTRACT.keySet().stream().map(OpenApiContractTest::shape)
                .toList());
        List<String> unexplained = backendOperations().stream()
                .filter(op -> !contractShapes.contains(shape(op)) && !outside.contains(shape(op)))
                .toList();
        assertThat(unexplained).as("backend endpoints neither in openapi.yaml nor in OUTSIDE_CONTRACT").isEmpty();
    }

    @Test
    void servedContractOperationsConformOrAreKnownGaps() throws Exception {
        when(projects.register(any())).thenReturn(new RegisteredProject(
                new Project(3, "Spring PetClinic", Instant.parse("2026-11-24T09:12:00Z")), "T".repeat(43)));
        when(analysisRepository.projectExists(anyLong())).thenReturn(true);

        Set<String> backendShapes = new TreeSet<>(backendOperations().stream().map(OpenApiContractTest::shape)
                .toList());
        Map<String, List<String>> violations = new TreeMap<>();
        StringBuilder report = new StringBuilder("# Backend against docs/api/openapi.yaml\n\n"
                + "| Operation | Served by the backend | Result |\n|---|---|---|\n");
        for (String op : contractOperations()) {
            if (!backendShapes.contains(shape(op))) {
                report.append("| ").append(op).append(" | no | not implemented yet (ADR 0011) |\n");
                continue;
            }
            List<String> errors = callAndValidate(op);
            if (!errors.isEmpty()) {
                violations.put(op, errors);
            }
            report.append("| ").append(op).append(" | yes | ")
                    .append(errors.isEmpty() ? "conforms" : "does not conform: " + String.join("; ", errors))
                    .append(" |\n");
        }
        Path out = Path.of("target", "contract");
        Files.createDirectories(out);
        Files.writeString(out.resolve("backend-contract.md"), report);

        assertThat(violations.keySet()).as("non-conforming operations (see target/contract/backend-contract.md)")
                .isEqualTo(KNOWN_GAPS.keySet());
    }

    @SuppressWarnings("unchecked")
    private List<String> callAndValidate(String op) throws Exception {
        String method = op.substring(0, op.indexOf(' '));
        String path = op.substring(op.indexOf(' ') + 1);
        Map<String, Object> operation = (Map<String, Object>) ((Map<String, Object>) ((Map<String, Object>)
                contract.get("paths")).get(path)).get(method.toLowerCase());
        var builder = request(HttpMethod.valueOf(method), BASE + path.replaceAll("\\{[^}]+}", "1"))
                .with(csrf()).with(httpBasic(TestPlatformUsers.EMAIL, TestPlatformUsers.PASSWORD));
        Object example = example(operation);
        if (example != null) {
            builder.contentType("application/json").content(json.writeValueAsString(example));
        }
        MockHttpServletResponse response = mvc.perform(builder).andReturn().getResponse();
        String status = Integer.toString(response.getStatus());
        Map<String, Object> responses = (Map<String, Object>) operation.get("responses");
        if (!responses.containsKey(status)) {
            return List.of("status " + status + " is not documented");
        }
        Map<String, Object> documented = resolve((Map<String, Object>) responses.get(status));
        Map<String, Object> content = (Map<String, Object>) documented.get("content");
        if (content == null || response.getContentAsString().isEmpty()) {
            return List.of();
        }
        Map<String, Object> media = (Map<String, Object>) content.values().iterator().next();
        List<String> errors = new ArrayList<>();
        new SchemaCheck(contract).check((Map<String, Object>) media.get("schema"),
                json.readValue(response.getContentAsString(), Object.class), "$", errors);
        return errors;
    }

    @SuppressWarnings("unchecked")
    private static Object example(Map<String, Object> operation) {
        Map<String, Object> body = (Map<String, Object>) operation.get("requestBody");
        if (body == null) {
            return null;
        }
        Map<String, Object> media = (Map<String, Object>) ((Map<String, Object>) body.get("content"))
                .get("application/json");
        return media == null ? null : media.get("example");
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> resolve(Map<String, Object> node) {
        Object ref = node.get("$ref");
        if (ref == null) {
            return node;
        }
        Object target = contract;
        for (String part : ((String) ref).substring(2).split("/")) {
            target = ((Map<String, Object>) target).get(part);
        }
        return resolve((Map<String, Object>) target);
    }
}
