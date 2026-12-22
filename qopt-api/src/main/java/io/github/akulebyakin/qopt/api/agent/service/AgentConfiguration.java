package io.github.akulebyakin.qopt.api.agent.service;

import java.time.Clock;
import java.util.List;

import io.github.akulebyakin.qopt.api.agent.persistence.AgentKeyRepository;
import io.github.akulebyakin.qopt.api.agent.service.tool.AgentTool;
import io.github.akulebyakin.qopt.api.agent.service.tool.AssistantToolAdapter;
import io.github.akulebyakin.qopt.api.agent.service.tool.CancelVerificationTool;
import io.github.akulebyakin.qopt.api.agent.service.tool.ConnectionStatusTool;
import io.github.akulebyakin.qopt.api.agent.service.tool.GetVerificationTool;
import io.github.akulebyakin.qopt.api.agent.service.tool.ProjectOf;
import io.github.akulebyakin.qopt.api.agent.service.tool.RequestVerificationTool;
import io.github.akulebyakin.qopt.api.assistant.service.tool.GetProblemTool;
import io.github.akulebyakin.qopt.api.assistant.service.tool.GetSuggestionTool;
import io.github.akulebyakin.qopt.api.assistant.service.tool.GetVerificationResultTool;
import io.github.akulebyakin.qopt.api.assistant.service.tool.ListProblemsTool;
import io.github.akulebyakin.qopt.api.assistant.service.tool.ListSuggestionsTool;
import io.github.akulebyakin.qopt.api.assistant.service.tool.SummarizePlanChangeTool;
import io.github.akulebyakin.qopt.api.project.service.ProjectService;
import io.github.akulebyakin.qopt.api.verification.service.VerificationService;
import io.micrometer.core.instrument.MeterRegistry;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The MCP server for AI agents (ADR 0063) with its tools in a fixed order: the six read-only tools of the chat
 * assistant (ADR 0046, ADR 0068) and four of its own. The latter are no {@code AssistantTool} beans, so the chat
 * assistant never gets the tools that change data.
 */
@Configuration(proxyBeanMethods = false)
public class AgentConfiguration {

    @Bean
    @SuppressWarnings("java:S107")
    McpServer agentMcpServer(ProjectService projects, VerificationService verifications,
            ListProblemsTool listProblems, GetProblemTool getProblem, ListSuggestionsTool listSuggestions,
            GetSuggestionTool getSuggestion, GetVerificationResultTool getVerificationResult,
            SummarizePlanChangeTool summarizePlanChange, JsonMapper json, MeterRegistry meters, Clock clock,
            @Value("${qopt.agents.tool-calls-per-minute:60}") int perMinute,
            @Value("${qopt.agents.max-result-chars:60000}") int maxResultChars, AgentKeyRepository reads) {
        ProjectOf projectOf = new ProjectOf(reads);
        List<AgentTool> tools = List.of(
                new ConnectionStatusTool(projects),
                new AssistantToolAdapter(listProblems),
                new AssistantToolAdapter(getProblem),
                new AssistantToolAdapter(listSuggestions),
                new AssistantToolAdapter(getSuggestion),
                new RequestVerificationTool(verifications, projectOf),
                new GetVerificationTool(verifications, projectOf),
                new AssistantToolAdapter(getVerificationResult),
                new AssistantToolAdapter(summarizePlanChange),
                new CancelVerificationTool(verifications, projectOf));
        return new McpServer(tools, new ToolCallLimit(perMinute, clock), maxResultChars, json, meters);
    }
}
