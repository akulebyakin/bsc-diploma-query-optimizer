package io.github.akulebyakin.qopt.api.contract;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import com.fasterxml.jackson.databind.JsonNode;

import org.junit.jupiter.api.Test;

/**
 * The role table of {@code docs/api/guides/authentication.md} (section 5) says what {@code x-qopt-roles} of
 * {@code docs/api/openapi.yaml} says, which {@code OpenApiContractIT} compares with the checks in the code. So the
 * page a reader trusts cannot drift from what the service enforces.
 */
class RolesTableTest {

    static final Path GUIDE = Path.of("..", "docs", "api", "guides", "authentication.md");
    static final List<String> COLUMNS = List.of("GUEST", "DEVELOPER", "TECH_LEAD", "DBA", "ADMINISTRATOR");
    static final List<String> METHODS = List.of("GET", "POST", "PUT", "PATCH", "DELETE");

    @Test
    void theGuideListsEveryOperationWithTheRolesOfTheContract() throws Exception {
        assertThat(rowsOfTheGuide()).isEqualTo(rowsOfTheContract());
    }

    /** Operation ID to the row cells ("yes" or "-" per column, then "SCRIPT_CLIENT" marker). */
    static Map<String, List<String>> rowsOfTheGuide() throws Exception {
        Map<String, List<String>> rows = new TreeMap<>();
        for (String line : Files.readAllLines(GUIDE)) {
            if (!line.startsWith("| `") || METHODS.stream().noneMatch(m -> line.contains("| `" + m + " "))) {
                continue;
            }
            String[] cells = line.split("\\|");
            String first = cells[1].trim();
            String operationId = first.substring(1, first.indexOf('`', 1));
            List<String> row = new ArrayList<>();
            for (int i = 3; i < 3 + COLUMNS.size(); i++) {
                row.add(cells[i].trim());
            }
            row.add(first.endsWith("¹") ? "SCRIPT_CLIENT" : "");
            rows.put(operationId, row);
        }
        return rows;
    }

    static Map<String, List<String>> rowsOfTheContract() {
        Map<String, List<String>> rows = new TreeMap<>();
        JsonNode paths = ContractDocument.read().root().path("paths");
        paths.fields().forEachRemaining(path -> path.getValue().fields().forEachRemaining(method -> {
            JsonNode operation = method.getValue();
            if (!operation.has("operationId")) {
                return;
            }
            List<String> roles = new ArrayList<>();
            operation.path("x-qopt-roles").forEach(role -> roles.add(role.asText()));
            boolean guest = roles.contains("GUEST");
            List<String> row = new ArrayList<>();
            for (String column : COLUMNS) {
                row.add(guest || roles.contains(column) ? "yes" : "-");
            }
            row.add(roles.contains("SCRIPT_CLIENT") ? "SCRIPT_CLIENT" : "");
            rows.put(operation.get("operationId").asText(), row);
        }));
        return rows;
    }
}
