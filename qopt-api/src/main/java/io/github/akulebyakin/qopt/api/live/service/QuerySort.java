package io.github.akulebyakin.qopt.api.live.service;

/** Order of the queries: most time in total, longest on average, or run most often; always the largest first. */
public enum QuerySort {
    TIME, SLOWEST, FREQUENT
}
