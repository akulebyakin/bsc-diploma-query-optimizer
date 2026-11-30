package io.github.akulebyakin.qopt.scenario;

import java.util.List;

/** The document is not a valid scenario; the messages name the members (JSON pointers) and the rule. */
public class InvalidScenarioException extends Exception {

    private final List<String> problems;

    public InvalidScenarioException(List<String> problems) {
        super("invalid scenario: " + String.join("; ", problems));
        this.problems = List.copyOf(problems);
    }

    public List<String> problems() {
        return problems;
    }
}
