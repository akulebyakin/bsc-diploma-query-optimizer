package io.github.akulebyakin.qopt.api.assistant.service.guard;

/**
 * Language of a message, English ({@code EN}) or Russian ({@code RU}) (the two languages of the assistant, ADR 0046): Russian when at least a
 * quarter of the letters are Cyrillic, otherwise English. SQL and identifiers in a Russian message are Latin, hence the
 * low threshold.
 */
public final class LanguageDetector {

    public static final String ENGLISH = "EN";
    public static final String RUSSIAN = "RU";

    private LanguageDetector() {
    }

    public static String detect(String text) {
        long letters = 0;
        long cyrillic = 0;
        for (int i = 0; i < text.length(); ) {
            int cp = text.codePointAt(i);
            if (Character.isLetter(cp)) {
                letters++;
                if (Character.UnicodeScript.of(cp) == Character.UnicodeScript.CYRILLIC) {
                    cyrillic++;
                }
            }
            i += Character.charCount(cp);
        }
        return letters > 0 && cyrillic * 4 >= letters ? RUSSIAN : ENGLISH;
    }
}
