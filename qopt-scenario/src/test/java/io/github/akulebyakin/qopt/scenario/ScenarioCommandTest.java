package io.github.akulebyakin.qopt.scenario;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Exit codes and messages of the command line that need no Docker. */
class ScenarioCommandTest {

    @TempDir
    Path dir;

    final ByteArrayOutputStream out = new ByteArrayOutputStream();
    final ByteArrayOutputStream err = new ByteArrayOutputStream();

    int run(String... args) {
        return ScenarioCommand.execute(args, new PrintStream(out, true, StandardCharsets.UTF_8),
                new PrintStream(err, true, StandardCharsets.UTF_8));
    }

    @Test
    void validatePrintsTheDigestOfAValidScenario() throws Exception {
        Path file = Files.writeString(dir.resolve("s.json"), ScenarioReaderTest.MINIMAL);
        assertThat(run("validate", file.toString())).isEqualTo(ScenarioCommand.OK);
        assertThat(out.toString(StandardCharsets.UTF_8)).contains("valid scenario")
                .contains(ScenarioReader.sha256(ScenarioReaderTest.MINIMAL)).contains("CREATE_INDEX");
    }

    @Test
    void anInvalidScenarioOrAMissingFileOrBadUsageExitWithOne() throws Exception {
        Path bad = Files.writeString(dir.resolve("bad.json"), "{\"schemaVersion\": 1}");
        assertThat(run("validate", bad.toString())).isEqualTo(ScenarioCommand.INVALID);
        assertThat(err.toString(StandardCharsets.UTF_8)).contains("invalid:");
        assertThat(run("validate", dir.resolve("none.json").toString())).isEqualTo(ScenarioCommand.INVALID);
        assertThat(run("explain", "x")).isEqualTo(ScenarioCommand.INVALID);
        assertThat(run()).isEqualTo(ScenarioCommand.INVALID);
        Path ok = Files.writeString(dir.resolve("s.json"), ScenarioReaderTest.MINIMAL);
        assertThat(run("run", ok.toString())).isEqualTo(ScenarioCommand.INVALID);
        assertThat(err.toString(StandardCharsets.UTF_8)).contains("--snapshots");
    }

    @Test
    void aMissingCopyIsRefusedBeforeAContainerStarts() throws Exception {
        Path ok = Files.writeString(dir.resolve("s.json"), ScenarioReaderTest.MINIMAL);
        assertThat(run("run", ok.toString(), "--snapshots", dir.toString())).isEqualTo(ScenarioCommand.REFUSED);
        assertThat(err.toString(StandardCharsets.UTF_8)).contains("refused").contains("shop.dump");
    }
}
