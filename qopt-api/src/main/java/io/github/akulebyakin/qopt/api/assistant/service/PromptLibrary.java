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
import io.github.akulebyakin.qopt.api.problemtype.service.ProblemTypeCard;

/**
 * The system prompt and the message templates of the assistant, read once from {@code src/main/resources/assistant/}
 * (documented verbatim in {@code docs/ai-assistant/03-prompts.md}; {@code PromptDocumentationTest} compares them).
 * Placeholders are {@code {{name}}}; only platform values (ids, the language, a card of the catalogue) are filled in, never user text.
 */
public class PromptLibrary {

    static final String SYSTEM = "assistant/system-prompt.md";

    /** Message templates (operation {@code sendMessage}, member {@code template}). */
    public enum Template {
        EXPLAIN_FULL_SCAN("assistant/templates/explain-full-scan.md"),
        EXPLAIN_N_PLUS_ONE("assistant/templates/explain-n-plus-one.md"),
        EXPLAIN_CHECK("assistant/templates/explain-check.md"),
        /** The three questions offered in a conversation about a problem (ADR 0104). */
        PROBLEM_WHY_SLOW("assistant/templates/problem-why-slow.md"),
        PROBLEM_FIX("assistant/templates/problem-fix.md"),
        PROBLEM_PLACE("assistant/templates/problem-place.md"),
        EXPLAIN_SUGGESTION("assistant/templates/explain-suggestion.md"),
        /** Three ready questions about a kind of problem, without a found problem (ADR 0084). */
        EXPLAIN_PROBLEM_TYPE("assistant/templates/explain-problem-type.md"),
        PROBLEM_TYPE_EXAMPLE("assistant/templates/problem-type-example.md"),
        PROBLEM_TYPE_FIX("assistant/templates/problem-type-fix.md"),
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

    /** @param type the card of the kind of problem the conversation is about, or null */
    public String system(long projectId, String language, Long pinnedProblemId, ProblemTypeCard type) {
        String pinned = type != null ? about(type) : pinnedProblemId == null ? ""
                : "- This conversation is about problem " + pinnedProblemId + " of this project. \"This problem\" "
                        + "means problem " + pinnedProblemId + "; get_problem without an id reads it.";
        return system.replace("{{projectId}}", Long.toString(projectId))
                .replace("{{language}}", LanguageDetector.RUSSIAN.equals(language) ? "Russian" : "English")
                .replace("{{pinnedProblem}}", pinned)
                .strip();
    }

    private static String about(ProblemTypeCard type) {
        String example = type.fixCode() == null ? "" : " For example: " + type.fixCode().replaceAll("\\s+", " ");
        return String.join("\n",
                "- This conversation is about one kind of problem in general, " + type.name() + " (" + type.type()
                        + "), as the page \"Problem types\" describes it, not about a problem found in the project. "
                        + "\"This problem\" means this kind. Answer from this description and your knowledge of it; "
                        + "call a tool only when the user asks about their project.",
                "  - What it is: " + type.description(),
                "  - Found when: " + type.foundWhen(),
                "  - Typical fix: " + type.fix() + example,
                "  - How the platform checks the fix: " + type.fixCheck());
    }

    /** @param problemType name of the kind of problem of the conversation, or null */
    public String template(Template template, String problemType) {
        return templates.get(template).replace("{{problemType}}", problemType).strip().replace('\n', ' ');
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
