package io.github.akulebyakin.qopt.api.problem.persistence;

/**
 * A statement of an endpoint whose text matches one of the "top" facts of a CHATTY_REQUEST finding (ADR 0081).
 *
 * @param text          the shortened text of the fact
 * @param sql           the whole normalized text
 * @param fingerprintId the query; two different ones for one text mean that the shortened text is ambiguous
 * @param problemId     another finding of that query at the endpoint in the same analysis; null when it has none
 */
public record TopStatementRow(String text, String sql, long fingerprintId, Long problemId) {
}
