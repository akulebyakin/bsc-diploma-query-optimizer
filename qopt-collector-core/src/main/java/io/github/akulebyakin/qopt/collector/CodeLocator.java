package io.github.akulebyakin.qopt.collector;

import io.github.akulebyakin.qopt.protocol.CodeLocation;
import java.lang.reflect.Modifier;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Finds the first call-stack frame whose class is in the configured application packages (US1.2).
 *
 * <p>Generated classes are skipped: Spring CGLIB proxies ({@code Foo$$SpringCGLIB$$0}), other {@code $$} classes
 * (Hibernate and ByteBuddy proxies, lambdas) and JDK dynamic proxies. The real method frame of a proxied bean follows
 * the proxy frame, so skipping the proxy yields the application method.
 *
 * <p>A repository base class shared by many repositories says nothing about the query, so the next application frame
 * above it is taken when there is one (ADR 0074).
 */
public final class CodeLocator {

    private static final String COLLECTOR_PACKAGE = CodeLocator.class.getPackageName() + ".";

    private static final StackWalker WALKER = StackWalker.getInstance(StackWalker.Option.RETAIN_CLASS_REFERENCE);

    private static final String SPRING_DATA_BASE = "org.springframework.data.jpa.repository.support.SimpleJpaRepository";

    /** JDK dynamic proxy classes are named {@code $Proxy<n>}; user classes such as {@code Foo$ProxyHelper} are not. */
    private static final Pattern JDK_PROXY = Pattern.compile("(^|[.$])\\$Proxy\\d+$");

    /** Method of a lambda body, e.g. {@code lambda$run$0}; the name inside is the method that contains it. */
    private static final Pattern LAMBDA = Pattern.compile("lambda\\$(.+)\\$\\d+");

    private static final Pattern ANONYMOUS = Pattern.compile("(\\$\\d+)+$");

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
        // the name decides first: method and line of a frame are costly to read, and most frames are not the application
        return WALKER.walk(frames -> locate(frames.filter(f -> isApplicationClass(f.getClassName())).map(
                f -> new Frame(f.getClassName(), f.getMethodName(), f.getLineNumber(),
                        f.getDeclaringClass()))));
    }

    /**
     * Location of the first matching frame in {@code frames} (innermost first) that is no shared repository base class;
     * the shared one when no other frame matches; null without a matching frame.
     */
    CodeLocation locate(Stream<Frame> frames) {
        Frame shared = null;
        for (Iterator<Frame> it = frames.filter(this::isApplicationFrame).iterator(); it.hasNext();) {
            Frame frame = it.next();
            if (!isSharedRepository(frame.type())) {
                return location(frame);
            }
            shared = shared == null ? frame : shared;
        }
        return shared == null ? null : location(shared);
    }

    /**
     * Entry point of the current thread in application code, as {@code Class.method}: the last application frame of the
     * stack, without {@code main} if there is another one. {@code unknown} without an application frame.
     */
    String outermost() {
        return WALKER.walk(frames -> outermost(frames.filter(f -> isApplicationClass(f.getClassName())).map(
                f -> new Frame(f.getClassName(), f.getMethodName(), f.getLineNumber()))));
    }

    String outermost(Stream<Frame> frames) {
        Frame last = null;
        for (Iterator<Frame> it = frames.filter(this::isApplicationFrame).iterator(); it.hasNext();) {
            Frame frame = it.next();
            if (last == null || !"main".equals(frame.methodName())) {
                last = frame;
            }
        }
        if (last == null) {
            return "unknown";
        }
        // the simple name, as for a named run; an anonymous class goes by the class around it
        String type = ANONYMOUS.matcher(last.className()).replaceFirst("");
        type = type.substring(Math.max(type.lastIndexOf('.'), type.lastIndexOf('$')) + 1);
        Matcher lambda = LAMBDA.matcher(last.methodName());
        return type + "." + (lambda.matches() ? lambda.group(1) : last.methodName());
    }

    private static CodeLocation location(Frame f) {
        return new CodeLocation(f.className(), f.methodName(), f.lineNumber() > 0 ? f.lineNumber() : -1);
    }

    /** A Spring Data base class of the application ({@code repositoryBaseClass}) or an abstract repository or DAO. */
    static boolean isSharedRepository(Class<?> type) {
        if (type == null) {
            return false;
        }
        for (Class<?> c = type.getSuperclass(); c != null; c = c.getSuperclass()) {
            if (SPRING_DATA_BASE.equals(c.getName())) {
                return true;
            }
        }
        String name = type.getSimpleName();
        return Modifier.isAbstract(type.getModifiers()) && !type.isInterface()
                && (name.contains("Repository") || name.toLowerCase(Locale.ROOT).contains("dao"));
    }

    boolean isApplicationFrame(Frame frame) {
        return isApplicationClass(frame.className());
    }

    /** The package is checked first, because this runs for every frame of every statement. */
    private boolean isApplicationClass(String cls) {
        for (String prefix : prefixes) {
            if (cls.startsWith(prefix)) {
                return !cls.startsWith(COLLECTOR_PACKAGE) && !isGenerated(cls);
            }
        }
        return false;
    }

    private static boolean isGenerated(String cls) {
        return cls.contains("$$") || cls.startsWith("jdk.proxy") || cls.contains("$HibernateProxy")
                || cls.contains("$ByteBuddy") || (cls.contains("$Proxy") && JDK_PROXY.matcher(cls).find());
    }

    /** One stack frame; separated from {@link StackWalker.StackFrame} so that tests can build stacks. */
    record Frame(String className, String methodName, int lineNumber, Class<?> type) {

        Frame(String className, String methodName, int lineNumber) {
            this(className, methodName, lineNumber, null);
        }
    }
}
