package io.github.akulebyakin.qopt.api.problemtype.service;

import java.util.List;

import io.github.akulebyakin.qopt.commons.reference.ProblemType;

/**
 * What the platform tells about a kind of problem, whether or not a project has it (ADR 0084).
 *
 * @param group     heading the kind stands under
 * @param now       example before the fix
 * @param afterFix  the same example after it
 * @param foundWhen the rule of the check with its default threshold
 * @param fixCode   short example of the fix, or null when there is no typical one
 * @param fixCheck  how the platform checks that the fix helped
 */
public record ProblemTypeCard(ProblemType type, String name, String group, String description, Example now,
        Example afterFix, String foundWhen, String fix, String fixCode, String fixCheck) {

    /** One side of the example: a label and the relative lengths of its bars (one bar per query, trip or read). */
    public record Example(String label, List<Integer> bars) {

        public Example {
            bars = List.copyOf(bars);
        }
    }
}
