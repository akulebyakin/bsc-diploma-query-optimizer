package io.github.akulebyakin.qopt.replay;

import java.util.List;
import java.util.Map;

/**
 * How one replayed statement was prepared. Contains no synthesized values (they come from the snapshot and may be
 * personal data); {@code valuesDigest} identifies them. Caller-supplied fixed values (e.g. page size, offset) are not
 * snapshot data and are recorded as text.
 */
public record StatementEvidence(String sql, int parameterSets, List<String> bindings, List<String> notes,
                                String valuesDigest, Map<Integer, String> fixedValues) {

    public StatementEvidence {
        bindings = List.copyOf(bindings);
        notes = List.copyOf(notes);
        fixedValues = Map.copyOf(fixedValues);
    }
}
