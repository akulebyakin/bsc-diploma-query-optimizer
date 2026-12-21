package io.github.akulebyakin.qopt.api.agent.service.tool;

import java.util.LinkedHashMap;
import java.util.Map;

import io.github.akulebyakin.qopt.api.verification.service.VerificationView;

/** The fields of a verification an agent polls (SCR-08), without the masked name of the requester. */
final class VerificationFacts {

    private VerificationFacts() {
    }

    static Map<String, Object> of(VerificationView v) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("verificationId", v.id());
        m.put("suggestionId", v.suggestionId());
        m.put("suggestionTitle", v.suggestionTitle());
        m.put("problemId", v.problemId());
        m.put("status", v.status().name());
        m.put("queuePosition", v.queuePosition());
        m.put("repetitions", v.repetitions());
        m.put("requestedAt", text(v.requestedAt()));
        m.put("startedAt", text(v.startedAt()));
        m.put("finishedAt", text(v.finishedAt()));
        m.put("verdict", v.verdict() == null ? null : v.verdict().name());
        m.put("failureReason", v.failureReason());
        return m;
    }

    private static String text(java.time.Instant instant) {
        return instant == null ? null : instant.toString();
    }
}
