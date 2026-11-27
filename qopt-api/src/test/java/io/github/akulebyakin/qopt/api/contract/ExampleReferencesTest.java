package io.github.akulebyakin.qopt.api.contract;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import com.fasterxml.jackson.databind.JsonNode;

import org.junit.jupiter.api.Test;

/**
 * The example references of {@code docs/api/openapi.yaml} and the files of {@code docs/api/examples} match (issue #203):
 * every reference names an existing file; a file is referenced from the operation it was captured from, under the
 * status in its name ({@code 409-name-taken.json} under 409, {@code request-*.json} under the request body), or from
 * the shared response of that status; and every file is referenced. {@code ApiExamplesIT} compares the files with real
 * responses; this test needs no service.
 */
class ExampleReferencesTest {

    static final String PREFIX = "./examples/";

    final JsonNode root = ContractDocument.read().root();

    @Test
    void everyReferenceNamesAFileCapturedForThatOperationAndStatus() {
        List<String> problems = new ArrayList<>();
        root.path("paths").fields().forEachRemaining(path -> path.getValue().fields().forEachRemaining(method -> {
            JsonNode operation = method.getValue();
            if (!operation.has("operationId")) {
                return;
            }
            String operationId = operation.get("operationId").asText();
            references(operation.path("requestBody")).forEach(ref ->
                    expect(ref, operationId, "request-", problems));
            operation.path("responses").fields().forEachRemaining(response ->
                    references(response.getValue()).forEach(ref ->
                            expect(ref, operationId, response.getKey() + "-", problems)));
        }));
        root.path("components").path("responses").fields().forEachRemaining(shared -> references(shared.getValue())
                .forEach(ref -> {
                    String file = ref.substring(PREFIX.length());
                    String status = file.substring(file.indexOf('/') + 1).split("-")[0];
                    if (!sharedResponseOf(status).equals(shared.getKey())) {
                        problems.add(ref + " is a " + status + " example under the shared response " + shared.getKey());
                    }
                    exists(ref, problems);
                }));
        assertThat(problems).isEmpty();
    }

    @Test
    void everyExampleFileIsReferenced() {
        Set<String> referenced = new TreeSet<>();
        references(root).forEach(ref -> referenced.add(ref.substring(PREFIX.length())));

        assertThat(ExampleFiles.onDisk()).isEqualTo(referenced);
    }

    @Test
    void examplesHaveASummaryAndAValue() throws Exception {
        for (String file : ExampleFiles.onDisk()) {
            JsonNode example = ContractDocument.YAML.readTree(ExampleFiles.ROOT.resolve(file).toFile());
            assertThat(example.path("summary").asText()).as(file).isNotBlank();
            assertThat(example.has("value")).as(file).isTrue();
        }
    }

    private static void expect(String ref, String operationId, String namePrefix, List<String> problems) {
        String expected = PREFIX + operationId + "/" + namePrefix;
        if (!ref.startsWith(expected)) {
            problems.add(ref + " is referenced from " + operationId + " " + namePrefix + "...");
        }
        exists(ref, problems);
    }

    private static void exists(String ref, List<String> problems) {
        if (!Files.isRegularFile(ExampleFiles.ROOT.resolve(ref.substring(PREFIX.length())))) {
            problems.add(ref + " does not exist");
        }
    }

    private static String sharedResponseOf(String status) {
        return Map.of("400", "MalformedRequest", "401", "Unauthorized", "403", "Forbidden", "404", "NotFound",
                "406", "NotAcceptable", "415", "UnsupportedMediaType", "422", "ValidationFailed",
                "500", "InternalError").getOrDefault(status, "?");
    }

    /** Every {@code $ref} to an example file below the node. */
    private static List<String> references(JsonNode node) {
        List<String> refs = new ArrayList<>();
        if (node.isObject()) {
            JsonNode ref = node.get("$ref");
            if (ref != null && ref.asText().startsWith(PREFIX)) {
                refs.add(ref.asText());
            }
            node.fields().forEachRemaining(field -> refs.addAll(references(field.getValue())));
        } else if (node.isArray()) {
            node.forEach(item -> refs.addAll(references(item)));
        }
        return refs;
    }
}
