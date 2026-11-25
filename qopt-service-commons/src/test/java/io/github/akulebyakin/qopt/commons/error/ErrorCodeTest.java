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

    /** Codes that step B1 of the back-end plan adds to the contract; allowed in the enum before the contract has them. */
    static final Set<String> AHEAD_OF_CONTRACT = Set.of("VERIFICATION_NOT_CANCELLABLE");

    /** The values of {@code Problem.code.enum} in the contract. */
    static Set<String> contractCodes() throws IOException {
        String yaml = Files.readString(CONTRACT);
        int problem = yaml.indexOf("\n    Problem:\n");
        assertThat(problem).as("schema Problem in %s", CONTRACT).isPositive();
        Matcher m = Pattern.compile("\\n        code:\\s*\\n\\s+type: string\\s*\\n\\s+enum:\\s*\\[([^\\]]*)]")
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
            "UNAUTHENTICATED, 401", "INVALID_CREDENTIALS, 401", "ACCOUNT_DEACTIVATED, 403", "FORBIDDEN, 403",
            "NOT_FOUND, 404", "VALIDATION_FAILED, 422", "PROJECT_NAME_TAKEN, 409", "DECISION_CONFLICT, 409",
            "VERIFICATION_RUNNING, 409", "VERIFICATION_NOT_CANCELLABLE, 409", "NO_SNAPSHOT, 422", "NO_WORKLOAD, 422",
            "SNAPSHOT_EXISTS, 409", "SNAPSHOT_NOT_IN_FOLDER, 422", "SNAPSHOT_FORMAT, 422", "SNAPSHOT_VERSION, 422",
            "EMAIL_TAKEN, 409", "OWN_ACCOUNT, 409", "INTERNAL, 500"})
    void httpStatusMatchesTheContract(ErrorCode code, int status) {
        assertThat(code.httpStatus()).isEqualTo(status);
    }

    @Test
    void everyCodeHasAnHttpErrorStatus() {
        assertThat(ErrorCode.values()).hasSize(19)
                .allSatisfy(c -> assertThat(c.httpStatus()).isBetween(400, 599));
    }
}
