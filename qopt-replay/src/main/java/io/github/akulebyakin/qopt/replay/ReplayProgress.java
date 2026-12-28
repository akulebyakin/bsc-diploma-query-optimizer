package io.github.akulebyakin.qopt.replay;

/**
 * Told how far a verification has come (ADR 0103). Called on the thread that measures, always between two runs and never
 * inside a measured time, so an implementation has to be quick and must not throw.
 */
public interface ReplayProgress {

    ReplayProgress NONE = new ReplayProgress() {
        @Override
        public void preparing() {
            // nobody listens
        }

        @Override
        public void measuring(int run) {
            // nobody listens
        }

        @Override
        public void judging() {
            // nobody listens
        }
    };

    /** The copy is there; both variants are created, changed and warmed up. */
    void preparing();

    /** A measured run is about to start: 1 to twice the runs per variant, because the variants alternate at random. */
    void measuring(int run);

    /** All runs are measured; plans, statistics and verdict follow. */
    void judging();
}
