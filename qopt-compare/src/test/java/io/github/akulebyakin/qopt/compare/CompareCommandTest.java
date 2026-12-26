package io.github.akulebyakin.qopt.compare;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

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
        return CompareCommand.execute(args, null, ComparisonRunner::run, new PrintStream(out, true, StandardCharsets.UTF_8),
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
        assertThat(err.toString(StandardCharsets.UTF_8)).contains("usage:", "run needs --snapshots <dir>", "cannot read",
                "invalid: ", "database copy not found: petclinic.dump");
    }

    /** A pipeline compares the images it has just built, in every scenario, and fails for the worst answer. */
    @Test
    void runsSeveralDocumentsWithTheImagesOfThePipeline(@TempDir Path folder) throws Exception {
        String http = EXAMPLES.resolve("http-request.json").toString();
        String job = EXAMPLES.resolve("scheduled-job.json").toString();
        List<String> images = new ArrayList<>();
        PrintStream sink = new PrintStream(out, true, StandardCharsets.UTF_8);
        CompareCommand.Runner runner = (comparison, snapshots) -> {
            images.add(comparison.beforeImage() + " " + comparison.afterImage());
            if (images.size() == 1) {
                throw new IllegalStateException("not ready");
            }
            return ComparisonReportTest.report(100, 300, Set.of(), Set.of());
        };

        int code = CompareCommand.execute(new String[] {"run", http, job, "--snapshots", ".", "--before", "shop:main",
            "--after", "shop:42", "--out", folder.resolve("reports").toString()}, null, runner, sink, sink);

        assertThat(code).isEqualTo(CompareCommand.WORSE);
        assertThat(images).containsExactly("shop:main shop:42", "shop:main shop:42");
        assertThat(folder.resolve("reports/scheduled-job.json")).content().contains("\"SLOWER\"");
        assertThat(folder.resolve("reports/http-request.json")).doesNotExist();
        assertThat(out.toString(StandardCharsets.UTF_8)).contains("failed: IllegalStateException: not ready", "Slower (");
    }

    @Test
    void refusesAnUnknownOption() {
        assertThat(execute("run", "a.json", "--snapshot", "dir")).isEqualTo(CompareCommand.INVALID);
        assertThat(execute("run", "a.json", "--snapshots")).isEqualTo(CompareCommand.INVALID);
        assertThat(execute("run", "--snapshots", "dir")).isEqualTo(CompareCommand.INVALID);
        assertThat(err.toString(StandardCharsets.UTF_8)).contains("option without a value: --snapshot",
                "option without a value: --snapshots", "no comparison given");
    }

    @Test
    void sendsTheResultWithTheKeyOfTheProject() throws Exception {
        List<String> received = new ArrayList<>();
        AtomicInteger answer = new AtomicInteger(202);
        HttpServer platform = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        platform.createContext("/api/v1/ingest/version-tests", exchange -> {
            received.add(exchange.getRequestHeaders().getFirst("Authorization") + " "
                    + new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            exchange.sendResponseHeaders(answer.get(), -1);
            exchange.close();
        });
        platform.start();
        try {
            ReportUpload upload = new ReportUpload("http://127.0.0.1:" + platform.getAddress().getPort() + "/", "key-1");
            PrintStream errors = new PrintStream(err, true, StandardCharsets.UTF_8);
            ComparisonReport same = ComparisonReportTest.report(100, 100, Set.of(), Set.of());
            ComparisonReport slower = ComparisonReportTest.report(100, 300, Set.of(), Set.of());

            assertThat(CompareCommand.finish(same, upload, errors)).isEqualTo(CompareCommand.OK);
            assertThat(received).singleElement().asString().startsWith("Bearer key-1 {\"protocolVersion\":1,")
                    .contains("\"outcome\":\"NO_DIFFERENCE\"");
            answer.set(401);
            assertThat(CompareCommand.finish(same, upload, errors)).isEqualTo(CompareCommand.FAILED);
            assertThat(CompareCommand.finish(slower, upload, errors)).isEqualTo(CompareCommand.WORSE);
            assertThat(err.toString(StandardCharsets.UTF_8)).contains("result not sent: the platform answered 401")
                    .doesNotContain("key-1");
        } finally {
            platform.stop(0);
        }
    }

    @Test
    void refusesAnUploadThatCannotWorkBeforeTheRun(@TempDir Path folder) {
        String example = EXAMPLES.resolve("http-request.json").toString();
        assertThat(execute("run", example, "--snapshots", folder.toString(), "--upload", "https://qopt.example.org"))
                .isEqualTo(CompareCommand.INVALID);
        assertThat(err.toString(StandardCharsets.UTF_8)).contains("--upload needs the project's access key in QOPT_TOKEN");
        assertThatThrownBy(() -> new ReportUpload("qopt.example.org", "k")).isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @CsvSource({"SLOWER,2", "DIFFERENT_RESULT,2", "TOO_NOISY,4", "FASTER,0", "NO_DIFFERENCE,0", "INCONCLUSIVE,0"})
    void aWorseVersionFailsAPipeline(Outcome outcome, int code) {
        assertThat(CompareCommand.exitCode(outcome)).isEqualTo(code);
    }
}
