package io.github.akulebyakin.qopt.protocol;

import java.util.Objects;

/**
 * First stack frame inside the configured application packages ({@code qopt.app-packages}).
 *
 * @param className  fully qualified class name
 * @param methodName method name
 * @param lineNumber source line, or -1 if unknown
 */
public record CodeLocation(String className, String methodName, int lineNumber) {

    public CodeLocation {
        Objects.requireNonNull(className, "className");
        Objects.requireNonNull(methodName, "methodName");
    }
}
