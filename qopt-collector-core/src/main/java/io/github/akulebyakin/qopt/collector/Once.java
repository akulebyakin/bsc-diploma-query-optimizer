package io.github.akulebyakin.qopt.collector;

import java.util.function.Supplier;

/**
 * Asks {@code source} until it answers without an exception and then keeps the answer, null included. The starters use
 * it for beans that are looked up on every request or run: a lookup in the Spring container costs more than a
 * statement (NFR1).
 */
public final class Once<T> implements Supplier<T> {

    private final Supplier<T> source;
    private volatile Answer<T> answer;

    public Once(Supplier<T> source) {
        this.source = source;
    }

    @Override
    public T get() {
        Answer<T> known = answer;
        if (known == null) {
            // two threads may both ask at first; a singleton bean is the same for both
            known = new Answer<>(source.get());
            answer = known;
        }
        return known.value();
    }

    private record Answer<T>(T value) {
    }
}
