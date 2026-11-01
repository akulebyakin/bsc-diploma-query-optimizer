package io.github.akulebyakin.qopt.replay;

import io.github.akulebyakin.qopt.protocol.ParamShape;

import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * A captured statement to replay: normalized SQL with {@code ?} placeholders and the value shape of each bind parameter.
 *
 * @param sql         normalized statement text as captured by the collector
 * @param shapes      one shape per bind parameter (index 1..n)
 * @param fixedValues explicit values for some parameter indexes, used instead of synthesis (for example a page size);
 *                    recorded in the evidence as caller-supplied
 */
public record FocusedStatement(String sql, List<ParamShape> shapes, Map<Integer, Object> fixedValues) {

    public FocusedStatement {
        Objects.requireNonNull(sql, "sql");
        shapes = List.copyOf(shapes);
        fixedValues = Map.copyOf(fixedValues);
    }

    public FocusedStatement(String sql, List<ParamShape> shapes) {
        this(sql, shapes, Map.of());
    }
}
