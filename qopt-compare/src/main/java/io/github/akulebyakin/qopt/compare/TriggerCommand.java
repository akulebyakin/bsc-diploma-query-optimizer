package io.github.akulebyakin.qopt.compare;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** A command on this machine that starts the scenario. */
final class TriggerCommand {

    private static final int SHOWN = 3000;

    private TriggerCommand() {
    }

    /** @throws IllegalStateException if it fails, with the end of its output, or does not end in time */
    static void run(List<String> command, Map<String, String> environment, Duration timeout)
            throws IOException, InterruptedException {
        ProcessBuilder builder = new ProcessBuilder(command).redirectErrorStream(true);
        builder.environment().putAll(environment);
        Process process = builder.start();
        // read all the time, or a command with much output would stop at a full pipe
        CompletableFuture<String> output = CompletableFuture.supplyAsync(() -> read(process.getInputStream()));
        if (!process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS)) {
            process.destroyForcibly();
            throw new IllegalStateException("the command did not end within " + timeout.toMillis() + " ms");
        }
        if (process.exitValue() != 0) {
            throw new IllegalStateException("the command ended with " + process.exitValue() + ":\n" + end(output));
        }
    }

    private static String read(InputStream output) {
        try (output) {
            return new String(output.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String end(CompletableFuture<String> output) throws InterruptedException {
        try {
            String log = output.get(5, TimeUnit.SECONDS);
            return log.substring(Math.max(0, log.length() - SHOWN));
        } catch (ExecutionException | TimeoutException e) {
            return "(its output could not be read)";
        }
    }
}
