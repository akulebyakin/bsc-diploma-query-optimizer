package io.github.akulebyakin.qopt.api.fixplan.service;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Finds the declarations of a method or constructor in Java source, without a compiler (ADR 0106). */
final class JavaMethods {

    /** What may stand between the parameters and the body. */
    private static final Pattern BODY = Pattern.compile("\\G\\s*(?:throws\\s[\\w\\s.,@$]+)?\\{");
    /** A word before the name that makes it no declaration of a method. */
    private static final Pattern OTHER = Pattern.compile("(?:^|\\W)(?:new|record)\\s+(?:[\\w$]+\\s*\\.\\s*)*$");
    private static final int LOOK_BACK = 200;

    /** Lines of a declaration with its body, from 1. */
    record Lines(int first, int last) {

        boolean contain(int line) {
            return first <= line && line <= last;
        }
    }

    private JavaMethods() {
    }

    /** Every declaration of {@code name} with a body, in the order of the file. */
    static List<Lines> find(String source, String name) {
        String code = withoutText(source);
        List<Lines> result = new ArrayList<>();
        Matcher call = Pattern.compile("(?<![\\w$.])" + Pattern.quote(name) + "\\s*\\(").matcher(code);
        while (call.find()) {
            int parameters = closing(code, call.end() - 1, '(', ')');
            Matcher body = BODY.matcher(code);
            if (parameters < 0 || !body.find(parameters + 1)
                    || OTHER.matcher(code.substring(Math.max(0, call.start() - LOOK_BACK), call.start())).find()) {
                continue;
            }
            int end = closing(code, body.end() - 1, '{', '}');
            if (end >= 0) {
                result.add(new Lines(line(code, call.start()), line(code, end)));
            }
        }
        return result;
    }

    private static int line(String code, int index) {
        return 1 + (int) code.substring(0, index).chars().filter(c -> c == '\n').count();
    }

    /** Position of the bracket that closes the one at {@code start}, or -1. */
    private static int closing(String code, int start, char open, char close) {
        int depth = 0;
        for (int i = start; i < code.length(); i++) {
            char c = code.charAt(i);
            if (c == open) {
                depth++;
            } else if (c == close && --depth == 0) {
                return i;
            }
        }
        return -1;
    }

    /** The source with spaces instead of comments, strings and characters; every line keeps its number. */
    private static String withoutText(String source) {
        StringBuilder code = new StringBuilder(source.length());
        int i = 0;
        while (i < source.length()) {
            int end = textEnd(source, i);
            if (end == i) {
                code.append(source.charAt(i++));
                continue;
            }
            for (; i < end; i++) {
                code.append(source.charAt(i) == '\n' ? '\n' : ' ');
            }
        }
        return code.toString();
    }

    /** End of the comment, string or character that starts at {@code i}; {@code i} when none does. */
    private static int textEnd(String source, int i) {
        if (source.startsWith("//", i)) {
            int end = source.indexOf('\n', i);
            return end < 0 ? source.length() : end;
        }
        if (source.startsWith("/*", i)) {
            int end = source.indexOf("*/", i + 2);
            return end < 0 ? source.length() : end + 2;
        }
        if (source.startsWith("\"\"\"", i)) {
            return quoteEnd(source, i + 3, "\"\"\"");
        }
        char c = source.charAt(i);
        return c == '"' || c == '\'' ? quoteEnd(source, i + 1, String.valueOf(c)) : i;
    }

    private static int quoteEnd(String source, int from, String quote) {
        int i = from;
        while (i < source.length() && !source.startsWith(quote, i)) {
            i += source.charAt(i) == '\\' ? 2 : 1;
        }
        return Math.min(source.length(), i + quote.length());
    }
}
