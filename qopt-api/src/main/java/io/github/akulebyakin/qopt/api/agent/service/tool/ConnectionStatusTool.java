package io.github.akulebyakin.qopt.api.agent.service.tool;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import io.github.akulebyakin.qopt.api.agent.service.AgentPrincipal;
import io.github.akulebyakin.qopt.api.assistant.service.llm.ToolSpec;
import io.github.akulebyakin.qopt.api.assistant.service.tool.ToolResult;
import io.github.akulebyakin.qopt.api.project.service.Connection;
import io.github.akulebyakin.qopt.api.project.service.ProjectService;
import io.github.akulebyakin.qopt.api.project.service.ProjectView;
import io.github.akulebyakin.qopt.api.security.Action;
import tools.jackson.databind.JsonNode;

/** {@code get_connection_status}: the key's project and whether its application sends statements (SCR-04). */
public class ConnectionStatusTool implements AgentTool {

    private final ProjectService projects;

    public ConnectionStatusTool(ProjectService projects) {
        this.projects = projects;
    }

    @Override
    public ToolSpec spec() {
        return new ToolSpec("get_connection_status",
                "Get this project's name and whether its application is connected (state WAITING, LIVE, IDLE, "
                        + "SILENT or REJECTED): statements received, endpoints, first and last statement, open problems, "
                        + "whether a database copy for verification exists. Call it first; an empty project has "
                        + "nothing to analyse yet.",
                "{\"type\":\"object\",\"properties\":{},\"additionalProperties\":false}");
    }

    @Override
    public Action action() {
        return Action.VIEW;
    }

    @Override
    public ToolResult run(JsonNode arguments, AgentPrincipal caller) {
        ProjectView project = projects.getProject(caller.projectId());
        Connection connection = projects.connection(caller.projectId());
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("projectId", project.id());
        data.put("projectName", project.name());
        data.put("state", connection.state().name());
        data.put("lastDataAt", connection.lastDataAt() == null ? null : connection.lastDataAt().toString());
        data.put("statementsReceived", connection.queries());
        data.put("endpoints", connection.endpoints());
        data.put("firstStatementAt", connection.firstQueryAt() == null ? null : connection.firstQueryAt().toString());
        data.put("statementsLast24h", project.queriesLast24h());
        data.put("openProblems", project.openProblems());
        data.put("hasDatabaseCopy", project.hasSnapshot());
        return new ToolResult(data, List.of("project:" + project.id()));
    }
}
