package io.github.akulebyakin.qopt.replay.params;

import java.util.List;

/**
 * A statement ready to replay.
 *
 * @param sql           executable statement text
 * @param parameterSets parameter values, one array per set (values never leave the replay; see {@code valuesDigest})
 * @param bindings      how each parameter was obtained, one line per parameter, recorded as evidence
 * @param notes         rewrites and caveats, recorded as evidence
 * @param valuesDigest  SHA-256 over all synthesized values; shows that two runs used the same values without storing them
 */
public record SynthesizedStatement(String sql, List<Object[]> parameterSets, List<String> bindings, List<String> notes,
                                   String valuesDigest) {

    public SynthesizedStatement {
        parameterSets = List.copyOf(parameterSets);
        bindings = List.copyOf(bindings);
        notes = List.copyOf(notes);
    }
}
