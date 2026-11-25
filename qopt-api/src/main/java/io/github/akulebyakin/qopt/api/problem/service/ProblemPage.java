package io.github.akulebyakin.qopt.api.problem.service;

import java.util.List;

/**
 * One page of the problem list with what the page says about the project.
 *
 * @param hasQueries      false = nothing collected yet (E-03)
 * @param fullScanSkipped true = the latest analysis had no database copy (I-03)
 */
public record ProblemPage(List<ProblemItem> items, boolean hasQueries, boolean fullScanSkipped, int number,
        int size, long totalElements, int totalPages) {

    public ProblemPage {
        items = List.copyOf(items);
    }
}
