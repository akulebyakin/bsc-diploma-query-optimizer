package io.github.akulebyakin.qopt.api.assistant.web;

import io.github.akulebyakin.qopt.api.ApiPaths;
import io.github.akulebyakin.qopt.api.ApiResponseTexts;
import io.github.akulebyakin.qopt.api.assistant.service.ConversationService;
import io.github.akulebyakin.qopt.api.assistant.service.SendCommand;
import io.github.akulebyakin.qopt.api.assistant.web.dto.AssistantConversation;
import io.github.akulebyakin.qopt.api.assistant.web.dto.AssistantInfo;
import io.github.akulebyakin.qopt.api.assistant.web.dto.AssistantMessage;
import io.github.akulebyakin.qopt.api.assistant.web.dto.CreateConversationRequest;
import io.github.akulebyakin.qopt.api.assistant.web.dto.FeedbackRequest;
import io.github.akulebyakin.qopt.api.assistant.web.dto.MessageExchange;
import io.github.akulebyakin.qopt.api.assistant.web.dto.SendMessageRequest;
import io.github.akulebyakin.qopt.api.security.Action;
import io.github.akulebyakin.qopt.api.security.Allowed;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The query tuning assistant (ADR 0046): operations {@code getAssistant}, {@code createConversation},
 * {@code getConversation}, {@code sendMessage} and {@code sendFeedback}. While the assistant is off
 * ({@code QOPT_ASSISTANT_CHAT_ENABLED=false}, the default) every one answers 404 {@code NOT_FOUND}.
 */
@RestController
@RequestMapping(ApiPaths.V1)
@Tag(name = "assistant")
@Validated
public class AssistantController {

    static final String UUID = "^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$";
    static final String DISABLED_OR_UNKNOWN = "The assistant is off, or the id is unknown (code `NOT_FOUND`)";

    private final ConversationService conversations;

    public AssistantController(ConversationService conversations) {
        this.conversations = conversations;
    }

    @Operation(operationId = "getAssistant", summary = "Whether the assistant is on, with its settings")
    @ApiResponse(responseCode = "200", description = "The assistant is on", content = @Content(
            mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = AssistantInfo.class)))
    @ApiResponse(responseCode = "404", description = DISABLED_OR_UNKNOWN, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @Allowed(Action.ASK_ASSISTANT)
    @GetMapping(path = "/assistant", produces = MediaType.APPLICATION_JSON_VALUE)
    public AssistantInfo getAssistant() {
        return AssistantMapper.info(conversations.info());
    }

    @Operation(operationId = "createConversation", summary = "Start a conversation about a project")
    @ApiResponse(responseCode = "201", description = "Conversation", content = @Content(
            mediaType = MediaType.APPLICATION_JSON_VALUE,
            schema = @Schema(implementation = AssistantConversation.class)))
    @ApiResponse(responseCode = "404", description = DISABLED_OR_UNKNOWN, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "503", description = "The conversation store is unavailable "
            + "(code `ASSISTANT_UNAVAILABLE`)", content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @Allowed(Action.ASK_ASSISTANT)
    @PostMapping(path = "/projects/{projectId}/assistant/conversations", consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<AssistantConversation> createConversation(@PathVariable long projectId,
            @Valid @RequestBody CreateConversationRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(AssistantMapper.conversation(
                conversations.create(projectId, request.problemId(), request.problemType())));
    }

    @Operation(operationId = "getConversation", summary = "A conversation with its last messages")
    @ApiResponse(responseCode = "200", description = "Conversation", content = @Content(
            mediaType = MediaType.APPLICATION_JSON_VALUE,
            schema = @Schema(implementation = AssistantConversation.class)))
    @ApiResponse(responseCode = "404", description = DISABLED_OR_UNKNOWN, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @Allowed(Action.ASK_ASSISTANT)
    @GetMapping(path = "/assistant/conversations/{conversationId}", produces = MediaType.APPLICATION_JSON_VALUE)
    public AssistantConversation getConversation(
            @Parameter(schema = @Schema(type = "string", format = "uuid"))
            @PathVariable @Pattern(regexp = UUID) String conversationId) {
        return AssistantMapper.conversation(conversations.get(conversationId));
    }

    @Operation(operationId = "sendMessage", summary = "Ask the assistant; returns the question and the answer")
    @ApiResponse(responseCode = "200", description = "The stored question and the answer", content = @Content(
            mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = MessageExchange.class)))
    @ApiResponse(responseCode = "404", description = DISABLED_OR_UNKNOWN, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "422", description = "Field errors (code `VALIDATION_FAILED`), or the message was "
            + "refused before any model saw it (code `ASSISTANT_INPUT_REFUSED`)", content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "429", description = "Rate limit or daily token budget reached (codes "
            + "`ASSISTANT_RATE_LIMITED`, `ASSISTANT_BUDGET_EXCEEDED`)",
            headers = @Header(name = "Retry-After", description = "Seconds until a new message is accepted",
                    schema = @Schema(type = "integer")),
            content = @Content(mediaType = ApiResponseTexts.PROBLEM_JSON,
                    schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "503", description = "No model answered (code `ASSISTANT_UNAVAILABLE`)",
            content = @Content(mediaType = ApiResponseTexts.PROBLEM_JSON,
                    schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @Allowed(Action.ASK_ASSISTANT)
    @PostMapping(path = "/assistant/conversations/{conversationId}/messages",
            consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public MessageExchange sendMessage(
            @Parameter(schema = @Schema(type = "string", format = "uuid"))
            @PathVariable @Pattern(regexp = UUID) String conversationId,
            @Valid @RequestBody SendMessageRequest request) {
        return AssistantMapper.exchange(conversations.send(conversationId, new SendCommand(request.text(),
                request.template(), request.suggestionId(), request.verificationId(), request.language())));
    }

    @Operation(operationId = "sendFeedback", summary = "Thumbs up or down on an answer")
    @ApiResponse(responseCode = "200", description = "The rated answer", content = @Content(
            mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = AssistantMessage.class)))
    @ApiResponse(responseCode = "404", description = DISABLED_OR_UNKNOWN, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @Allowed(Action.ASK_ASSISTANT)
    @PutMapping(path = "/assistant/conversations/{conversationId}/messages/{messageId}/feedback",
            consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public AssistantMessage sendFeedback(
            @Parameter(schema = @Schema(type = "string", format = "uuid"))
            @PathVariable @Pattern(regexp = UUID) String conversationId,
            @Parameter(schema = @Schema(type = "string", format = "uuid"))
            @PathVariable @Pattern(regexp = UUID) String messageId,
            @Valid @RequestBody FeedbackRequest request) {
        return AssistantMapper.message(conversations.feedback(conversationId, messageId, request.rating()));
    }
}
