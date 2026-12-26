package io.github.akulebyakin.qopt.commons.error;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ErrorCodeTest {

    static final Path CONTRACT = Path.of("..", "docs", "api", "openapi.yaml");

    /** Codes allowed in the enum before the contract has them; empty when code and contract agree. */
    static final Set<String> AHEAD_OF_CONTRACT = Set.of();

    /** The values of {@code Problem.code.enum} in the contract. */
    static Set<String> contractCodes() throws IOException {
        String yaml = Files.readString(CONTRACT);
        int problem = yaml.indexOf("\n    Problem:\n");
        assertThat(problem).as("schema Problem in %s", CONTRACT).isPositive();
        // the code table in the description stands between the type and the enum
        Matcher m = Pattern.compile("\\n        code:\\s*\\n\\s+type: string\\s*\\n(?:.*\\n)*?\\s+enum:\\s*\\[([^\\]]*)]")
                .matcher(yaml);
        assertThat(m.find(problem)).as("Problem.code enum").isTrue();
        return Arrays.stream(m.group(1).split(",")).map(String::strip).filter(s -> !s.isEmpty())
                .collect(Collectors.toCollection(TreeSet::new));
    }

    @Test
    void everyContractCodeHasAnEnumValue() throws IOException {
        Set<String> enumCodes = EnumSet.allOf(ErrorCode.class).stream().map(Enum::name).collect(Collectors.toSet());
        assertThat(enumCodes).containsAll(contractCodes());
    }

    @Test
    void enumHasNoCodeThatTheContractDoesNotKnow() throws IOException {
        Set<String> extra = EnumSet.allOf(ErrorCode.class).stream().map(Enum::name)
                .collect(Collectors.toCollection(TreeSet::new));
        extra.removeAll(contractCodes());
        assertThat(extra).isSubsetOf(AHEAD_OF_CONTRACT);
    }

    @ParameterizedTest
    @CsvSource({
            "UNAUTHENTICATED, 401", "ACCOUNT_DEACTIVATED, 403", "FORBIDDEN, 403",
            "NOT_FOUND, 404", "VALIDATION_FAILED, 422", "MALFORMED_REQUEST, 400", "METHOD_NOT_ALLOWED, 405",
            "NOT_ACCEPTABLE, 406", "UNSUPPORTED_MEDIA_TYPE, 415", "PROJECT_NAME_TAKEN, 409", "DECISION_CONFLICT, 409",
            "VERIFICATION_RUNNING, 409", "VERIFICATION_NOT_CANCELLABLE, 409", "SUGGESTION_MERGED, 409", "NO_SNAPSHOT, 422", "NO_WORKLOAD, 422",
            "STATEMENT_CHANGES_DATA, 422", "INVALID_SCENARIO, 422",
            "SNAPSHOT_EXISTS, 409", "SNAPSHOT_NOT_IN_FOLDER, 422", "SNAPSHOT_FORMAT, 422", "SNAPSHOT_VERSION, 422",
            "EMAIL_TAKEN, 409", "OWN_ACCOUNT, 409", "ASSISTANT_INPUT_REFUSED, 422", "ASSISTANT_RATE_LIMITED, 429",
            "ASSISTANT_BUDGET_EXCEEDED, 429", "ASSISTANT_UNAVAILABLE, 503", "GITHUB_UNAVAILABLE, 503", "INTERNAL, 500"})
    void httpStatusMatchesTheContract(ErrorCode code, int status) {
        assertThat(code.httpStatus()).isEqualTo(status);
    }

    @Test
    void everyCodeHasAnHttpErrorStatus() {
        assertThat(ErrorCode.values()).hasSize(34)
                .allSatisfy(c -> assertThat(c.httpStatus()).isBetween(400, 599));
    }
}
