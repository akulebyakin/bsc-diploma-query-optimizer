package io.github.akulebyakin.qopt.api.assistant;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

/**
 * docs/ai-assistant/03-prompts.md quotes every prompt file of {@code src/main/resources/assistant/} verbatim, each in a
 * block after {@code <!-- prompt-file: <path> -->}. A changed prompt without the documentation (or the reverse) fails.
 */
class PromptDocumentationTest {

    private static final Path DOC = Path.of("../docs/ai-assistant/03-prompts.md");
    private static final Path PROMPTS = Path.of("src/main/resources/assistant");
    private static final Pattern BLOCK = Pattern.compile("<!-- prompt-file: (\\S+) -->\\n~~~text\\n(.*?)\\n~~~\\n",
            Pattern.DOTALL);

    @Test
    void theDocumentationQuotesEveryPromptFileVerbatim() throws IOException {
        Map<String, String> quoted = new LinkedHashMap<>();
        Matcher m = BLOCK.matcher(Files.readString(DOC, StandardCharsets.UTF_8));
        while (m.find()) {
            quoted.put(m.group(1), m.group(2));
        }
        Map<String, String> files = new LinkedHashMap<>();
        try (Stream<Path> walk = Files.walk(PROMPTS)) {
            for (Path file : walk.filter(Files::isRegularFile).sorted().toList()) {
                String name = PROMPTS.relativize(file).toString().replace('\\', '/');
                files.put(name, Files.readString(file, StandardCharsets.UTF_8).stripTrailing());
            }
        }
        assertThat(files).hasSize(12);
        assertThat(quoted).containsExactlyInAnyOrderEntriesOf(files);
    }
}
