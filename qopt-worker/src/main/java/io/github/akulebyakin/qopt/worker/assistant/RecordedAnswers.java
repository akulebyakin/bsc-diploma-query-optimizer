package io.github.akulebyakin.qopt.worker.assistant;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The provider {@code recorded} (ADR 0027 amendment): answers are files {@code <prompt sha256>.json} in a folder,
 * {@code {"model": ..., "inputTokens": ..., "outputTokens": ..., "answer": {...}}}. A prompt without a file has no
 * answer. It calls no model: it stands in for one in tests and demos, and replays answers recorded from a real
 * provider, so an experiment that used them can be repeated exactly.
 */
final class RecordedAnswers implements AssistantClient {

    private final Path folder;
    private final JsonMapper json;

    RecordedAnswers(Path folder, JsonMapper json) {
        this.folder = folder;
        this.json = json;
    }

    @Override
    public String provider() {
        return "recorded";
    }

    @Override
    public Optional<Reply> answer(String prompt, String promptSha256) {
        if (folder == null) {
            return Optional.empty();
        }
        Path file = folder.resolve(promptSha256 + ".json");
        if (!Files.isRegularFile(file)) {
            return Optional.empty();
        }
        try {
            JsonNode root = json.readTree(Files.readString(file));
            JsonNode answer = root.path("answer");
            return Optional.of(new Reply(root.path("model").asString(null),
                    answer.isMissingNode() ? "" : json.writeValueAsString(answer),
                    root.has("inputTokens") ? root.path("inputTokens").asInt() : null,
                    root.has("outputTokens") ? root.path("outputTokens").asInt() : null));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (RuntimeException e) {
            // a broken file is an answer in the wrong format, judged like one
            return Optional.of(new Reply(null, "", null, null));
        }
    }
}
