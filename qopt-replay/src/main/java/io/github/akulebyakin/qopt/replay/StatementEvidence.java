package io.github.akulebyakin.qopt.replay;

import java.util.List;

/**
 * How one replayed statement was prepared. Contains no parameter values (they come from the snapshot and may be
 * personal data); {@code valuesDigest} identifies them.
 */
public record StatementEvidence(String sql, int parameterSets, List<String> bindings, List<String> notes,
                                String valuesDigest) {

    public StatementEvidence {
        bindings = List.copyOf(bindings);
        notes = List.copyOf(notes);
    }
}
