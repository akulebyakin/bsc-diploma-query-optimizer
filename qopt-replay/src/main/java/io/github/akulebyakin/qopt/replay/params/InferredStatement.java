package io.github.akulebyakin.qopt.replay.params;

import java.util.List;

/**
 * Result of the column inference for one statement.
 *
 * @param executableSql statement to prepare; differs from the input only by restored literals listed in {@code notes}
 * @param bindings      one entry per JDBC parameter, in index order
 * @param notes         rewrites made to the statement text, recorded as evidence
 */
public record InferredStatement(String executableSql, List<ParameterBinding> bindings, List<String> notes) {

    public InferredStatement {
        bindings = List.copyOf(bindings);
        notes = List.copyOf(notes);
    }
}
