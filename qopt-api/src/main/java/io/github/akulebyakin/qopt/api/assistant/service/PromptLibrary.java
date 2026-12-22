package io.github.akulebyakin.qopt.api.assistant.service;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.EnumMap;
import java.util.HexFormat;
import java.util.Map;

import io.github.akulebyakin.qopt.api.assistant.service.guard.LanguageDetector;

/**
 * The system prompt and the message templates of the assistant, read once from {@code src/main/resources/assistant/}
 * (documented verbatim in {@code docs/ai-assistant/03-prompts.md}; {@code PromptDocumentationTest} compares them).
 * Placeholders are {@code {{name}}}; only platform values (ids, the language) are filled in, never user text.
 */
public class PromptLibrary {

    static final String SYSTEM = "assistant/system-prompt.md";

    /** Message templates (operation {@code sendMessage}, member {@code template}). */
    public enum Template {
        EXPLAIN_FULL_SCAN("assistant/templates/explain-full-scan.md"),
        EXPLAIN_N_PLUS_ONE("assistant/templates/explain-n-plus-one.md"),
        EXPLAIN_CHECK("assistant/templates/explain-check.md"),
        EXPLAIN_SUGGESTION("assistant/templates/explain-suggestion.md"),
        INTERPRET_VERIFICATION("assistant/templates/interpret-verification.md");

        private final String resource;

        Template(String resource) {
            this.resource = resource;
        }

        public String resource() {
            return resource;
        }
    }

    private final String system;
    private final Map<Template, String> templates = new EnumMap<>(Template.class);
    private final String version;

    public PromptLibrary() {
        this.system = read(SYSTEM);
        StringBuilder all = new StringBuilder(system);
        for (Template t : Template.values()) {
            templates.put(t, read(t.resource()));
            all.append(templates.get(t));
        }
        this.version = sha256(all.toString()).substring(0, 12);
    }

    /** First 12 hex characters of the SHA-256 of all prompt files: changes with every prompt edit. */
    public String version() {
        return version;
    }

    public String system(long projectId, String language, Long pinnedProblemId) {
        String pinned = pinnedProblemId == null ? ""
                : "- This conversation is about problem " + pinnedProblemId + " of this project. \"This problem\" "
                        + "means problem " + pinnedProblemId + "; get_problem without an id reads it.";
        return system.replace("{{projectId}}", Long.toString(projectId))
                .replace("{{language}}", LanguageDetector.RUSSIAN.equals(language) ? "Russian" : "English")
                .replace("{{pinnedProblem}}", pinned)
                .strip();
    }

    public String template(Template template, Long problemId, Long suggestionId, Long verificationId) {
        return templates.get(template)
                .replace("{{problemId}}", problemId == null ? "" : Long.toString(problemId))
                .replace("{{suggestionId}}", suggestionId == null ? "" : Long.toString(suggestionId))
                .replace("{{verificationId}}", verificationId == null ? "" : Long.toString(verificationId))
                .strip()
                .replace('\n', ' ');
    }

    static String read(String resource) {
        try (InputStream in = PromptLibrary.class.getClassLoader().getResourceAsStream(resource)) {
            if (in == null) {
                throw new IllegalStateException("prompt resource " + resource + " is missing");
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static String sha256(String text) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
