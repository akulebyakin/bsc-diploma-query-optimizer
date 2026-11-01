package io.github.akulebyakin.qopt.collector;

import io.github.akulebyakin.qopt.protocol.CodeLocation;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Finds the first call-stack frame whose class is in the configured application packages (US1.2).
 *
 * <p>Generated classes are skipped: Spring CGLIB proxies ({@code Foo$$SpringCGLIB$$0}), other {@code $$} classes
 * (Hibernate and ByteBuddy proxies, lambdas) and JDK dynamic proxies. The real method frame of a proxied bean follows
 * the proxy frame, so skipping the proxy yields the application method.
 */
public final class CodeLocator {

    private static final String COLLECTOR_PACKAGE = CodeLocator.class.getPackageName() + ".";

    private static final StackWalker WALKER = StackWalker.getInstance();

    /** JDK dynamic proxy classes are named {@code $Proxy<n>}; user classes such as {@code Foo$ProxyHelper} are not. */
    private static final Pattern JDK_PROXY = Pattern.compile("(^|[.$])\\$Proxy\\d+$");

    private final List<String> prefixes;

    /** @param appPackages package names such as {@code org.springframework.samples.petclinic}; empty disables lookup */
    public CodeLocator(List<String> appPackages) {
        this.prefixes = appPackages.stream()
                .map(String::trim)
                .filter(p -> !p.isEmpty())
                .map(p -> p.endsWith(".") ? p : p + ".")
                .toList();
    }

    /** Location of the current thread's first application frame, or null if none matches. */
    public CodeLocation locate() {
        if (prefixes.isEmpty()) {
            return null;
        }
        return WALKER.walk(frames -> locate(frames.map(
                f -> new Frame(f.getClassName(), f.getMethodName(), f.getLineNumber()))));
    }

    /** Location of the first matching frame in {@code frames} (innermost first), or null. */
    CodeLocation locate(Stream<Frame> frames) {
        Optional<Frame> first = frames.filter(this::isApplicationFrame).findFirst();
        return first.map(f -> new CodeLocation(f.className(), f.methodName(), f.lineNumber() > 0 ? f.lineNumber() : -1))
                .orElse(null);
    }

    boolean isApplicationFrame(Frame frame) {
        String cls = frame.className();
        if (cls.startsWith(COLLECTOR_PACKAGE) || isGenerated(cls)) {
            return false;
        }
        for (String prefix : prefixes) {
            if (cls.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isGenerated(String cls) {
        return cls.contains("$$") || JDK_PROXY.matcher(cls).find() || cls.startsWith("jdk.proxy")
                || cls.contains("$HibernateProxy") || cls.contains("$ByteBuddy");
    }

    /** One stack frame; separated from {@link StackWalker.StackFrame} so that tests can build stacks. */
    record Frame(String className, String methodName, int lineNumber) {
    }
}
