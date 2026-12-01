package io.github.akulebyakin.qopt.worker.assistant;

import java.util.List;
import java.util.Optional;

import io.github.akulebyakin.qopt.worker.analysis.Problem;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import tools.jackson.databind.json.JsonMapper;

/**
 * The AI assistant (US3.4, ADR 0027): after an analysis, it asks the provider about the project's open full-scan
 * problems, largest share first, at most {@code qopt.assistant.max-problems-per-run}, each prompt once (answers are
 * cached by prompt hash). Every answer is stored with its outcome; candidates that pass the checks become
 * recommendations labelled generated and unverified, which the same verification gate as the detector's judges. Log
 * lines carry ids and outcomes, never SQL or answer text.
 */
public class Assistant {

    private static final Logger log = LoggerFactory.getLogger(Assistant.class);

    private final AssistantRepository answers;
    private final AssistantClient client;
    private final AssistantProperties properties;
    private final JsonMapper json;

    Assistant(AssistantRepository answers, AssistantClient client, AssistantProperties properties, JsonMapper json) {
        this.answers = answers;
        this.client = client;
        this.properties = properties;
        this.json = json;
    }

    /** Asks about the project's open full scans; returns how many answers were stored. */
    public int consult(long projectId) {
        List<Problem> problems = answers.openFullScans(projectId);
        int stored = 0;
        int asked = 0;
        for (Problem p : problems) {
            if (asked >= properties.maxProblemsPerRun()) {
                break;
            }
            if (p.fullScan() == null) {
                continue;
            }
            String prompt = AssistantPrompt.of(p);
            String sha = AssistantPrompt.sha256(prompt);
            if (answers.asked(p.id(), sha)) {
                continue;
            }
            asked++;
            Optional<AssistantClient.Reply> reply = client.answer(prompt, sha);
            AssistantAnswer answer = reply
                    .map(r -> AssistantAnswer.check(r.text(), p.fullScan().schema(), p.fullScan().table(), json))
                    .orElse(AssistantAnswer.none(AssistantAnswer.NO_ANSWER, "the provider gave no answer"));
            long id = answers.store(projectId, p.id(), answers.problemKey(p.id()), p.statementSql(),
                    p.fullScan().schema(), p.fullScan().table(), client.provider(), sha, reply.orElse(null), answer);
            stored++;
            log.info("Assistant answer {}: project={} problem={} outcome={} candidates={}", id, projectId, p.id(),
                    answer.outcome(), answer.candidates().size());
        }
        return stored;
    }
}
