package io.github.akulebyakin.qopt.compare;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/** Names of columns and JSON members that may differ; {@code created_at} also stands for {@code createdAt}. */
final class IgnoredFields {

    private final Set<String> names;

    IgnoredFields(List<String> names) {
        this.names = names.stream().map(IgnoredFields::normalize).collect(Collectors.toUnmodifiableSet());
    }

    boolean contains(String name) {
        return names.contains(normalize(name));
    }

    private static String normalize(String name) {
        return name.replace("_", "").toLowerCase(Locale.ROOT);
    }
}
