package io.github.akulebyakin.qopt.scenario;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.akulebyakin.qopt.replay.snapshot.ContainerSettings;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.testcontainers.containers.Container;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;

/**
 * The two example scenarios of {@code docs/scenarios/examples} run headless through the command line against a
 * PetClinic-shaped copy (PostgreSQL 18): the same engine and verdict as the verification job, the result document
 * written to a file. The verdicts are not presumed; the test checks what a run must hold. Needs Docker.
 */
class ScenarioRunIT {

    @TempDir
    static Path dir;

    @BeforeAll
    static void copyOfPetClinic() throws Exception {
        try (PostgreSQLContainer source = new PostgreSQLContainer(
                DockerImageName.parse(ContainerSettings.DEFAULT_IMAGE).asCompatibleSubstituteFor("postgres"))
                .withDatabaseName("petclinic")) {
            source.start();
            source.copyFileToContainer(MountableFile.forClasspathResource("petclinic-shaped.sql"), "/tmp/p.sql");
            exec(source, "psql", "-U", source.getUsername(), "-d", "petclinic", "-v", "ON_ERROR_STOP=1", "-q",
                    "-f", "/tmp/p.sql");
            exec(source, "pg_dump", "-U", source.getUsername(), "-Fc", "-f", "/tmp/petclinic.dump", "petclinic");
            source.copyFileFromContainer("/tmp/petclinic.dump", dir.resolve("petclinic.dump").toString());
        }
    }

    static void exec(PostgreSQLContainer c, String... command) throws Exception {
        Container.ExecResult r = c.execInContainer(command);
        if (r.getExitCode() != 0) {
            throw new IllegalStateException(String.join(" ", command) + ": " + r.getStderr());
        }
    }

    JsonNode runExample(String example) throws Exception {
        Path scenario = ScenarioReaderTest.EXAMPLES.resolve(example);
        Path out = dir.resolve(example.replace(".json", "-result.json"));
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        int code = ScenarioCommand.execute(new String[] {"run", scenario.toString(), "--snapshots", dir.toString(),
                "--out", out.toString()}, new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                new PrintStream(err, true, StandardCharsets.UTF_8));
        assertThat(code).as(err.toString(StandardCharsets.UTF_8)).isEqualTo(ScenarioCommand.OK);
        JsonNode result = new ObjectMapper().readTree(Files.readString(out));
        assertThat(result.path("resultVersion").asInt()).isEqualTo(1);
        assertThat(result.path("scenario").path("sha256").asText())
                .isEqualTo(ScenarioReader.sha256(Files.readString(scenario)));
        assertThat(result.path("verdict").path("verdict").asText())
                .isIn("IMPROVES", "NEUTRAL", "DEGRADES", "INCONCLUSIVE");
        assertThat(result.path("evidence").path("snapshotSha256").asText()).hasSize(64);
        return result;
    }

    @Test
    void theIndexExampleRunsWithItsOwnSettings() throws Exception {
        JsonNode r = runExample("petclinic-owner-prefix-index.json");

        assertThat(r.path("scenario").path("kind").asText()).isEqualTo("CREATE_INDEX");
        assertThat(r.path("runsMs").path("before").size()).isEqualTo(20);
        assertThat(r.path("runsMs").path("after").size()).isEqualTo(20);
        assertThat(r.path("evidence").path("measurement").path("orderSeed").asLong()).isEqualTo(20261130L);
        assertThat(r.path("evidence").path("synthesis").path("seed").asLong()).isEqualTo(7L);
        assertThat(r.path("evidence").path("change").asText()).contains("text_pattern_ops");
    }

    @Test
    void theNPlusOneExampleReadsTheSameIdsOnBothVariants() throws Exception {
        JsonNode r = runExample("petclinic-visits-batch-fetch.json");

        assertThat(r.path("scenario").path("kind").asText()).isEqualTo("N_PLUS_ONE_FIX");
        JsonNode e = r.path("evidence");
        assertThat(e.path("beforeWorkload").path("keysDigest").asText())
                .isEqualTo(e.path("afterWorkload").path("keysDigest").asText());
        assertThat(e.path("afterWorkload").path("childStatements").asInt())
                .isLessThan(e.path("beforeWorkload").path("childStatements").asInt());
        assertThat(e.path("measurement").path("latencyPerStatementNanos").asLong()).isEqualTo(200_000L);
        assertThat(e.path("notes").toString()).contains("pets.id (foreign key visits.pet_id in the copy)");
    }
}
