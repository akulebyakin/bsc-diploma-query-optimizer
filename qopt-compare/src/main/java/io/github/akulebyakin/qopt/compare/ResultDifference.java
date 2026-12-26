package io.github.akulebyakin.qopt.compare;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Whether both versions gave the same result. Every checked run is a map from a field name to a digest.
 *
 * @param differentFields fields of the new version that never look like those of the old one, or not in every run
 * @param unstableFields  fields that differ between runs of the old version itself, so they prove nothing
 */
public record ResultDifference(Set<String> differentFields, Set<String> unstableFields) {

    public ResultDifference {
        differentFields = Set.copyOf(differentFields);
        unstableFields = Set.copyOf(unstableFields);
    }

    public boolean same() {
        return differentFields.isEmpty();
    }

    static ResultDifference between(List<Map<String, String>> old, List<Map<String, String>> changed) {
        if (old.isEmpty() || changed.isEmpty()) {
            throw new IllegalArgumentException("both versions need a checked run");
        }
        Set<String> names = Stream.concat(old.stream(), changed.stream()).flatMap(r -> r.keySet().stream())
                .collect(Collectors.toCollection(TreeSet::new));
        Set<String> different = new TreeSet<>();
        Set<String> unstable = new TreeSet<>();
        for (String name : names) {
            // an absent field is a value of its own
            Set<String> expected = values(old, name);
            if (expected.size() > 1) {
                unstable.add(name);
            } else if (!expected.equals(values(changed, name))) {
                different.add(name);
            }
        }
        return new ResultDifference(different, unstable);
    }

    private static Set<String> values(List<Map<String, String>> runs, String name) {
        return runs.stream().map(r -> r.getOrDefault(name, "absent")).collect(Collectors.toSet());
    }
}
