package io.github.akulebyakin.qopt.worker.analysis.checks;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

import io.github.akulebyakin.qopt.commons.reference.EndpointKind;
import io.github.akulebyakin.qopt.protocol.ConnectionUse;
import io.github.akulebyakin.qopt.worker.analysis.Problem.Fact;
import io.github.akulebyakin.qopt.worker.analysis.StatementRow;

/**
 * C19 {@code HELD_CONNECTION} ({@code docs/checks/README.md}): a request or run keeps a database connection for a long
 * time and spends less than {@value #MAX_SQL_SHARE} of it in SQL. What it does meanwhile is not recorded; a remote call
 * inside the transaction is the usual cause. The problem is attached to the statement after which the longest wait
 * begins, so its place in code is the one next to the wait.
 *
 * <p>If the requests of an HTTP endpoint waited outside a transaction and Open Session in View is on in that service,
 * the setting keeps the connection and is named as the cause (ADR 0098).
 */
public final class HeldConnectionCheck implements RequestCheck {

    public static final String TYPE = "HELD_CONNECTION";
    static final double MAX_SQL_SHARE = 0.2;
    static final int MIN_REQUESTS = 3;

    private final Map<String, ConnectionUse> longUses;
    private final Set<String> openInView;
    private final boolean severalServices;
    private final Map<Accumulator.Key, Held> found = new LinkedHashMap<>();
    private final Map<String, Integer> requests = new LinkedHashMap<>();

    /**
     * @param longUses        uses of a connection that reach the time threshold, by request id
     * @param openInView      services with Open Session in View on, by application name
     * @param severalServices whether the project has several, so that the finding has to name its service
     */
    public HeldConnectionCheck(Map<String, ConnectionUse> longUses, Set<String> openInView, boolean severalServices) {
        this.longUses = longUses;
        this.openInView = openInView;
        this.severalServices = severalServices;
    }

    private static final class Held {
        private final Accumulator statements;
        private final List<Integer> heldMillis = new ArrayList<>();
        private final List<Integer> idleMillis = new ArrayList<>();
        private long heldNanos;
        private long databaseNanos;
        /** Waits outside a transaction, by service with Open Session in View on. */
        private final Map<String, Integer> outside = new HashMap<>();

        Held(String sql) {
            statements = new Accumulator(sql);
        }
    }

    @Override
    public void acceptRequest(List<StatementRow> request) {
        requests.merge(request.get(0).endpoint(), 1, Integer::sum);
        ConnectionUse use = longUses.get(request.get(0).requestId());
        if (use == null || use.databaseNanos() >= MAX_SQL_SHARE * use.heldNanos()) {
            return;
        }
        StatementRow before = request.get(0);
        for (StatementRow row : request) {
            if (row.startedAtMillis() <= use.idleSinceEpochMillis()) {
                before = row;
            }
        }
        StatementRow last = before;
        Held held = found.computeIfAbsent(new Accumulator.Key(last.endpoint(), last.fingerprint()),
                key -> new Held(last.sql()));
        held.statements.add(List.of(last));
        held.heldMillis.add(millis(use.heldNanos()));
        held.idleMillis.add(millis(use.idleNanos()));
        held.heldNanos += use.heldNanos();
        held.databaseNanos += use.databaseNanos();
        if (Boolean.FALSE.equals(use.idleInTransaction()) && last.service() != null
                && openInView.contains(last.service()) && EndpointKind.of(last.endpoint()) == EndpointKind.HTTP) {
            held.outside.merge(last.service(), 1, Integer::sum);
        }
    }

    @Override
    public List<CheckFinding> findings(Map<String, Long> endpointTotals) {
        List<CheckFinding> findings = new ArrayList<>();
        found.forEach((key, held) -> {
            if (held.heldMillis.size() < MIN_REQUESTS) {
                return;
            }
            String unit = EndpointKind.unitOf(key.endpoint());
            Accumulator statements = held.statements;
            // most of the waits decide: one request can differ from the others
            Optional<String> openSession = held.outside.entrySet().stream()
                    .filter(e -> 2 * e.getValue() > held.heldMillis.size()).map(Map.Entry::getKey).findFirst();
            findings.add(new CheckFinding(TYPE, key.endpoint(), key.fingerprint(), statements.sql,
                    statements.executions, statements.durationNanos,
                    Stats.share(statements.durationNanos, endpointTotals.get(key.endpoint())), statements.location(),
                    null, Stream.concat(openSession.stream().flatMap(this::byOpenSession), Stream.of(
                            Fact.of("held_median_ms", "Connection held (median, ms)",
                                    whole(Stats.median(held.heldMillis))),
                            Fact.of("held_max_ms", "Connection held (max, ms)", whole(Stats.max(held.heldMillis))),
                            Fact.of("sql_share", "Of that time in SQL",
                                    Math.round(100.0 * held.databaseNanos / held.heldNanos) + " %"),
                            Fact.of("idle_median_ms", "Longest wait without SQL (median, ms)",
                                    whole(Stats.median(held.idleMillis))),
                            Fact.of("affected_requests", Stats.units(unit) + " with such a wait",
                                    held.heldMillis.size()),
                            Fact.of("requests", Stats.units(unit) + " analysed", requests.get(key.endpoint())),
                            Fact.of("cause", "Cause", openSession.isPresent()
                                    ? "Open Session in View: no transaction was open during the wait, and the setting"
                                            + " keeps the connection until the response is written."
                                    : "Not recorded. Usually a call to another service inside the"
                                            + " transaction; the wait begins after this statement."),
                            Fact.of("advice", "Fix", openSession.isPresent()
                                    ? "Set spring.jpa.open-in-view=false. First load every lazy association that is"
                                            + " read outside a transaction, inside @Transactional (JOIN FETCH or"
                                            + " @EntityGraph): without the setting it fails with"
                                            + " LazyInitializationException."
                                    : "Move the call out of the transaction: read, commit, call, then"
                                            + " write in a second transaction. With Open Session in View on, the"
                                            + " connection can stay with the request after the transaction ends."),
                            Fact.of("no_suggestion_reason", "Why no verified suggestion",
                                    "The time is spent in the application; the replay measures SQL statements."))).toList()));
        });
        return findings;
    }

    /** Leads from this finding to the one about the setting ({@code v_problem_list.lead_problem_id}). */
    private Stream<Fact> byOpenSession(String service) {
        Fact setting = Fact.of("cause_type", "Caused by", OpenSessionInViewCheck.TYPE);
        return severalServices ? Stream.of(Fact.of("service", "Service", service), setting) : Stream.of(setting);
    }

    private static int millis(long nanos) {
        return (int) Math.min(Integer.MAX_VALUE, Math.round(nanos / 1e6));
    }

    private static String whole(double value) {
        return String.format(Locale.ROOT, "%,d", Math.round(value));
    }
}
