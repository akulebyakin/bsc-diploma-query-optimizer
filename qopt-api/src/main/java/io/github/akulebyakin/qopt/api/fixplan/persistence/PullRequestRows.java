package io.github.akulebyakin.qopt.api.fixplan.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.util.Arrays;
import java.util.Collection;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** Statements on {@code repository_connection}, {@code fix_pull_request} and its fixes (V42, ADR 0092). */
@Repository
public class PullRequestRows {

    private final JdbcClient jdbc;

    public PullRequestRows(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<RepositoryConnection> connection(long projectId) {
        return jdbc.sql("SELECT * FROM repository_connection WHERE project_id = :project").param("project", projectId)
                .query((rs, n) -> new RepositoryConnection(rs.getLong("project_id"), rs.getString("repository"),
                        rs.getString("base_branch"), rs.getBytes("token_encrypted"),
                        rs.getObject("installation_id", Long.class), rs.getBoolean("workflow_found"),
                        rs.getObject("workflow_pull_number", Integer.class), rs.getString("workflow_pull_url"),
                        rs.getTimestamp("connected_at").toInstant())).optional();
    }

    /** Connects the project, or replaces its repository and access; {@code connected_at} is the database clock. */
    public void connect(RepositoryConnection connection, Long userId) {
        jdbc.sql("""
                INSERT INTO repository_connection (project_id, repository, base_branch, token_encrypted,
                                                   installation_id, workflow_found, connected_by_user_id)
                VALUES (:project, :repository, :base, :token, :installation, :workflow, :user)
                ON CONFLICT (project_id) DO UPDATE SET repository = EXCLUDED.repository,
                    base_branch = EXCLUDED.base_branch, token_encrypted = EXCLUDED.token_encrypted,
                    installation_id = EXCLUDED.installation_id, workflow_found = EXCLUDED.workflow_found,
                    workflow_pull_number = NULL, workflow_pull_url = NULL,
                    connected_by_user_id = EXCLUDED.connected_by_user_id,
                    connected_at = now()""")
                .param("project", connection.projectId()).param("repository", connection.repository())
                .param("base", connection.baseBranch()).param("token", connection.tokenEncrypted(), Types.BINARY)
                .param("installation", connection.installationId(), Types.BIGINT)
                .param("workflow", connection.workflowFound()).param("user", userId, Types.BIGINT).update();
    }

    public void workflowFound(long projectId) {
        jdbc.sql("UPDATE repository_connection SET workflow_found = true WHERE project_id = :project")
                .param("project", projectId).update();
    }

    /** Remembers the pull request that adds the workflow; until it is merged the workflow counts as missing. */
    public void workflowPull(long projectId, int number, String url) {
        jdbc.sql("""
                UPDATE repository_connection SET workflow_pull_number = :number, workflow_pull_url = :url
                 WHERE project_id = :project""")
                .param("number", number).param("url", url).param("project", projectId).update();
    }

    /** The pull request with the workflow was merged or closed. */
    public void workflowPullEnded(long projectId) {
        jdbc.sql("""
                UPDATE repository_connection SET workflow_pull_number = NULL, workflow_pull_url = NULL
                 WHERE project_id = :project""").param("project", projectId).update();
    }

    public void disconnect(long projectId) {
        jdbc.sql("DELETE FROM repository_connection WHERE project_id = :project").param("project", projectId).update();
    }

    /** The newest pull request of the project. */
    public Optional<PullRequestRow> latest(long projectId) {
        return jdbc.sql("""
                SELECT r.*, (SELECT u.full_name_masked FROM v_user_account_masked u
                              WHERE u.id = r.started_by_user_id) AS started_by, ARRAY(SELECT i.fix_plan_item_id FROM fix_pull_request_item i
                                   WHERE i.pull_request_id = r.id ORDER BY 1) AS fixes
                  FROM fix_pull_request r WHERE r.project_id = :project ORDER BY r.id DESC LIMIT 1""")
                .param("project", projectId).query(PullRequestRows::row).optional();
    }

    /** Records a start, unless a change of the project is not finished; then empty. */
    @Transactional
    public Optional<Long> start(RepositoryConnection connection, Collection<Long> fixIds, Long userId) {
        Optional<Long> id = jdbc.sql("""
                INSERT INTO fix_pull_request (project_id, repository, base_branch, started_by_user_id)
                VALUES (:project, :repository, :base, :user)
                ON CONFLICT (project_id) WHERE finished_at IS NULL DO NOTHING
                RETURNING id""")
                .param("project", connection.projectId()).param("repository", connection.repository())
                .param("base", connection.baseBranch()).param("user", userId, Types.BIGINT)
                .query(Long.class).optional();
        id.ifPresent(request -> jdbc.sql("""
                INSERT INTO fix_pull_request_item (pull_request_id, fix_plan_item_id)
                SELECT :request, i.id FROM fix_plan_item i WHERE i.project_id = :project AND i.id IN (:fixes)""")
                .param("request", request).param("project", connection.projectId()).param("fixes", fixIds).update());
        return id;
    }

    public void running(long id, String branch, long runId, String url) {
        jdbc.sql("UPDATE fix_pull_request SET branch = :branch, run_id = :run, url = :url WHERE id = :id")
                .param("branch", branch).param("run", runId).param("url", url).param("id", id).update();
    }

    /**
     * Takes the turn to ask GitHub about an unfinished change; false when somebody asked after {@code before}, so
     * that many open pages ask no more often than one.
     */
    public boolean takeTurn(long id, Instant before) {
        return jdbc.sql("""
                UPDATE fix_pull_request SET looked_at = now()
                 WHERE id = :id AND finished_at IS NULL AND looked_at < :before""")
                .param("id", id).param("before", Timestamp.from(before)).update() > 0;
    }

    public void opened(long id, int number, String url, String checks) {
        jdbc.sql("""
                UPDATE fix_pull_request SET status = 'OPEN', number = :number, url = :url, checks = :checks
                 WHERE id = :id AND finished_at IS NULL""")
                .param("number", number).param("url", url).param("checks", checks).param("id", id).update();
    }

    /** The end of a change; false when it had ended before. */
    public boolean finished(long id, String status, String failure, String checks) {
        return jdbc.sql("""
                UPDATE fix_pull_request SET status = :status, failure = :failure, finished_at = now(),
                       checks = coalesce(CAST(:checks AS varchar), checks)
                 WHERE id = :id AND finished_at IS NULL""")
                .param("status", status).param("failure", failure).param("checks", checks).param("id", id)
                .update() > 0;
    }

    private static PullRequestRow row(ResultSet rs, int rowNum) throws SQLException {
        Timestamp finished = rs.getTimestamp("finished_at");
        return new PullRequestRow(rs.getLong("id"), rs.getString("repository"), rs.getString("base_branch"),
                rs.getString("branch"), rs.getString("status"), rs.getString("failure"), rs.getString("checks"),
                rs.getObject("run_id", Long.class), rs.getObject("number", Integer.class), rs.getString("url"),
                rs.getTimestamp("started_at").toInstant(), rs.getObject("started_by_user_id", Long.class),
                rs.getString("started_by"),
                finished == null ? null : finished.toInstant(),
                Arrays.asList((Long[]) rs.getArray("fixes").getArray()));
    }
}
