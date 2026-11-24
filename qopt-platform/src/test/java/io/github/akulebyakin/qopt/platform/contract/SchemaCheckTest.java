package io.github.akulebyakin.qopt.platform.contract;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

/** The schema check must find what it claims to find; otherwise the contract test would pass on anything. */
class SchemaCheckTest {

    @SuppressWarnings("unchecked")
    private static final Map<String, Object> DOC = (Map<String, Object>) new Yaml(new SafeConstructor(
            new LoaderOptions())).load("""
            components:
              schemas:
                Summary:
                  type: object
                  required: [id, name]
                  properties:
                    id: { type: integer }
                    name: { type: string }
                    note: { type: [string, 'null'] }
                    state: { type: string, enum: [OPEN, CLOSED] }
                Detail:
                  allOf:
                    - $ref: '#/components/schemas/Summary'
                    - type: object
                      required: [tags]
                      properties:
                        tags: { type: array, items: { type: string } }
                Either:
                  oneOf:
                    - { type: string }
                    - { type: integer }
            """);

    @SuppressWarnings("unchecked")
    private static List<String> check(String schema, Object value) {
        List<String> errors = new ArrayList<>();
        new SchemaCheck(DOC).check(Map.of("$ref", "#/components/schemas/" + schema), value, "$", errors);
        return errors;
    }

    @Test
    void conformingObjectHasNoErrors() {
        assertThat(check("Summary", Map.of("id", 1, "name", "a", "state", "OPEN"))).isEmpty();
    }

    @Test
    void nullableTypeAcceptsNullAndItsType() {
        java.util.HashMap<String, Object> v = new java.util.HashMap<>(Map.of("id", 1, "name", "a"));
        v.put("note", null);
        assertThat(check("Summary", v)).isEmpty();
        v.put("note", 5);
        assertThat(check("Summary", v)).singleElement().asString().contains("$.note");
    }

    @Test
    void missingRequiredPropertyWrongTypeAndEnumAreReported() {
        assertThat(check("Summary", Map.of("id", "1", "state", "DONE"))).containsExactlyInAnyOrder(
                "$: missing required property 'name'",
                "$.id: expected integer, got String 1",
                "$.state: DONE is not one of [OPEN, CLOSED]");
    }

    @Test
    void arrayInsteadOfObjectIsReported() {
        assertThat(check("Summary", List.of())).containsExactly("$: expected object, got array");
    }

    @Test
    void allOfChecksEveryPartAndItemsAreChecked() {
        assertThat(check("Detail", Map.of("id", 1, "name", "a", "tags", List.of("x", 2))))
                .containsExactly("$.tags[1]: expected string, got Integer 2");
        assertThat(check("Detail", Map.of("id", 1, "name", "a"))).containsExactly("$: missing required property 'tags'");
    }

    @Test
    void oneOfNeedsExactlyOneMatch() {
        assertThat(check("Either", "x")).isEmpty();
        assertThat(check("Either", true)).singleElement().asString().contains("matches 0");
    }

    @Test
    void unresolvedReferenceFailsLoudly() {
        assertThatThrownBy(() -> check("Missing", Map.of())).isInstanceOf(IllegalArgumentException.class);
    }
}
