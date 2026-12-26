package io.github.akulebyakin.qopt.compare;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class CompareCommandTest {

    private static final Path EXAMPLES = Path.of("..", "docs", "comparisons", "examples");

    private final ByteArrayOutputStream out = new ByteArrayOutputStream();
    private final ByteArrayOutputStream err = new ByteArrayOutputStream();

    int execute(String... args) {
        return CompareCommand.execute(args, new PrintStream(out, true, StandardCharsets.UTF_8),
                new PrintStream(err, true, StandardCharsets.UTF_8));
    }

    @ParameterizedTest
    @ValueSource(strings = {"http-request.json", "scheduled-job.json"})
    void theDocumentedExamplesAreValid(String file) {
        assertThat(execute("validate", EXAMPLES.resolve(file).toString())).isZero();
        assertThat(out.toString(StandardCharsets.UTF_8)).startsWith("valid comparison ");
    }

    @Test
    void explainsAWrongCall(@TempDir Path folder) throws Exception {
        String example = EXAMPLES.resolve("http-request.json").toString();
        assertThat(execute()).isEqualTo(CompareCommand.INVALID);
        assertThat(execute("run", example)).isEqualTo(CompareCommand.INVALID);
        assertThat(execute("validate", folder.resolve("none.json").toString())).isEqualTo(CompareCommand.INVALID);
        assertThat(execute("validate", Files.writeString(folder.resolve("c.json"), "{}").toString()))
                .isEqualTo(CompareCommand.INVALID);
        assertThat(execute("run", example, "--snapshots", folder.toString())).isEqualTo(CompareCommand.INVALID);
        assertThat(err.toString(StandardCharsets.UTF_8)).contains("usage:", "--snapshots <dir>", "cannot read",
                "invalid: ", "database copy not found: petclinic.dump");
    }

    @ParameterizedTest
    @CsvSource({"SLOWER,2", "DIFFERENT_RESULT,2", "TOO_NOISY,4", "FASTER,0", "NO_DIFFERENCE,0", "INCONCLUSIVE,0"})
    void aWorseVersionFailsAPipeline(Outcome outcome, int code) {
        assertThat(CompareCommand.exitCode(outcome)).isEqualTo(code);
    }
}
