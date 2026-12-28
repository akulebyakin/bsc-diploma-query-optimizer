package io.github.akulebyakin.qopt.worker.analysis.checks;

import java.util.List;

/**
 * The checks of the catalog that the analysis runs (ADR 0050). A new check is added here; its card, reference row,
 * label and prompt line are listed in {@code docs/checks/README.md} section 5.
 */
public final class Checks {

    private Checks() {
    }

    /**
     * New instances for one run; the repeat threshold is the N+1 threshold of the run. The
     * analysis adds {@link HeldConnectionCheck}, which needs the connections of the requests.
     */
    public static List<RequestCheck> requestChecks(CheckProperties properties, int repeatThreshold) {
        if (!properties.enabled()) {
            return List.of();
        }
        return List.of(new RepeatedQueryCheck(), new ChattyRequestCheck(properties.chattyThreshold()),
                new WriteOneByOneCheck(repeatThreshold), new SequencePerRowCheck(repeatThreshold),
                new RowsReadAgainCheck(properties.repeatedRows()));
    }

    /** Checks over the generic plan of one SELECT fingerprint; the row threshold is the full-scan threshold. */
    public static List<PlanCheck> planChecks(CheckProperties properties, long tableRowThreshold) {
        if (!properties.enabled()) {
            return List.of();
        }
        return List.of(new PageCountScanCheck(tableRowThreshold),
                new UnboundedResultCheck(properties.largeResultRows()));
    }

    /** Checks over the JPA mapping report of the application (ADR 0064). */
    public static List<MappingCheck> mappingChecks(CheckProperties properties) {
        if (!properties.enabled()) {
            return List.of();
        }
        return List.of(new EagerFetchCheck(), new OpenSessionInViewCheck(), new InMemoryPaginationCheck());
    }

    /** Checks over the catalog of the analysis copy. */
    public static List<CatalogCheck> catalogChecks(CheckProperties properties) {
        return properties.enabled() ? List.of(new DuplicateIndexCheck(), new ForeignKeyIndexCheck()) : List.of();
    }
}
