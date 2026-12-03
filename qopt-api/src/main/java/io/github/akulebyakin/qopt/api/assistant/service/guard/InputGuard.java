package io.github.akulebyakin.qopt.api.assistant.service.guard;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

import io.github.akulebyakin.qopt.api.error.ApiException;
import io.github.akulebyakin.qopt.api.error.FieldErrorCode;
import io.github.akulebyakin.qopt.api.error.ProblemFactory;
import io.github.akulebyakin.qopt.commons.error.ErrorCode;

/**
 * Pre-processing of a user message before any model sees it (ADR 0046):
 * <ol>
 *   <li>Unicode normalization (NFC) and removal of control and format characters (zero-width, bidirectional
 *       overrides) except line feed and tab;</li>
 *   <li>length 1 to {@code maxLength} characters after that (422 {@code VALIDATION_FAILED} on {@code text} with
 *       {@code REQUIRED} or {@code TOO_LONG});</li>
 *   <li>the configured prompt-injection patterns, English and Russian, matched on a compatibility-folded (NFKC),
 *       lower-case copy with collapsed whitespace (422 {@code ASSISTANT_INPUT_REFUSED} with {@code reason});</li>
 *   <li>the language of the answer ({@link LanguageDetector}).</li>
 * </ol>
 * The patterns are a first filter, not a guarantee: the system prompt and the read-only tools are the other layers.
 */
public class InputGuard {

    /** {@code reason} of {@code ASSISTANT_INPUT_REFUSED}. */
    public static final String INJECTION = "PROMPT_INJECTION";

    private static final Pattern WHITESPACE = Pattern.compile("\\s+");

    private final int maxLength;
    private final List<Pattern> injection;

    public InputGuard(int maxLength, List<String> injectionPatterns) {
        this.maxLength = maxLength;
        this.injection = injectionPatterns.stream()
                .map(p -> Pattern.compile(p, Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE | Pattern.UNICODE_CHARACTER_CLASS))
                .toList();
    }

    /** A message that passed: the cleaned text and the language to answer in. */
    public record Accepted(String text, String language) {
    }

    /**
     * @throws ApiException {@code VALIDATION_FAILED} for an empty or too long message, {@code ASSISTANT_INPUT_REFUSED}
     *                      for an injection pattern
     */
    public Accepted check(String raw) {
        String text = clean(raw);
        if (text.isEmpty()) {
            throw fieldError(FieldErrorCode.REQUIRED);
        }
        if (text.codePointCount(0, text.length()) > maxLength) {
            throw fieldError(FieldErrorCode.TOO_LONG);
        }
        Optional<Pattern> hit = injectionPattern(text);
        if (hit.isPresent()) {
            throw new ApiException(ErrorCode.ASSISTANT_INPUT_REFUSED, "the message matches a prompt-injection pattern",
                    Map.of("reason", INJECTION));
        }
        return new Accepted(text, LanguageDetector.detect(text));
    }

    /** NFC, without control and format characters except line feed and tab, trimmed. */
    public static String clean(String raw) {
        if (raw == null) {
            return "";
        }
        String nfc = Normalizer.normalize(raw.replace("\r\n", "\n"), Normalizer.Form.NFC);
        StringBuilder out = new StringBuilder(nfc.length());
        nfc.codePoints().forEach(cp -> {
            int type = Character.getType(cp);
            boolean control = type == Character.CONTROL && cp != '\n' && cp != '\t';
            boolean format = type == Character.FORMAT;
            if (!control && !format) {
                out.appendCodePoint(cp);
            }
        });
        return out.toString().strip();
    }

    Optional<Pattern> injectionPattern(String text) {
        String folded = WHITESPACE.matcher(Normalizer.normalize(text, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT))
                .replaceAll(" ");
        return injection.stream().filter(p -> p.matcher(folded).find()).findFirst();
    }

    private static ApiException fieldError(FieldErrorCode code) {
        return new ApiException(ErrorCode.VALIDATION_FAILED, null,
                Map.of(ProblemFactory.FIELD_ERRORS, List.of(new ProblemFactory.FieldErrorItem("text", code))));
    }
}
