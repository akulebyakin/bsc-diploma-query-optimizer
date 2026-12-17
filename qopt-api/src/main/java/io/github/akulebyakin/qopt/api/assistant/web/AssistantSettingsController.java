package io.github.akulebyakin.qopt.api.assistant.web;

import java.util.Arrays;

import io.github.akulebyakin.qopt.api.ApiPaths;
import io.github.akulebyakin.qopt.api.ApiResponseTexts;
import io.github.akulebyakin.qopt.api.assistant.service.settings.ModelProvider;
import io.github.akulebyakin.qopt.api.assistant.service.settings.ModelSettingsService;
import io.github.akulebyakin.qopt.api.assistant.service.settings.ModelSlot;
import io.github.akulebyakin.qopt.api.assistant.web.dto.AssistantModelRequest;
import io.github.akulebyakin.qopt.api.assistant.web.dto.AssistantModelSetting;
import io.github.akulebyakin.qopt.api.assistant.web.dto.AssistantModelTestResult;
import io.github.akulebyakin.qopt.api.assistant.web.dto.AssistantProvider;
import io.github.akulebyakin.qopt.api.assistant.web.dto.AssistantSettings;
import io.github.akulebyakin.qopt.api.security.Action;
import io.github.akulebyakin.qopt.api.security.Allowed;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;

import org.springframework.http.MediaType;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Operations {@code getAssistantSettings}, {@code saveAssistantModel}, {@code removeAssistantModel} and
 * {@code testAssistantModel} (ADR 0054, ADMINISTRATOR): the provider, model and key of each model of the assistant,
 * chosen in the web interface instead of the deployment's environment. They work while the assistant is off, so an
 * administrator can switch it on.
 */
@RestController
@RequestMapping(ApiPaths.V1)
@Validated
@Tag(name = "assistant")
public class AssistantSettingsController {

    private static final String SLOT = "primary|fallback";
    private static final String UNAVAILABLE = "A key was given but no secret to encrypt it is configured (code "
            + "`ASSISTANT_UNAVAILABLE`)";

    private final ModelSettingsService settings;

    public AssistantSettingsController(ModelSettingsService settings) {
        this.settings = settings;
    }

    @Operation(operationId = "getAssistantSettings", summary = "Models of the assistant (ADMINISTRATOR)")
    @ApiResponse(responseCode = "200", description = "Settings", content = @Content(
            mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = AssistantSettings.class)))
    @Allowed(Action.CONFIGURE_ASSISTANT)
    @GetMapping(path = "/assistant/settings", produces = MediaType.APPLICATION_JSON_VALUE)
    public AssistantSettings getAssistantSettings() {
        return settings(settings.view());
    }

    @Operation(operationId = "saveAssistantModel", summary = "Choose the model of a slot (ADMINISTRATOR)")
    @ApiResponse(responseCode = "200", description = "Saved; the next message uses it", content = @Content(
            mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = AssistantSettings.class)))
    @ApiResponse(responseCode = "422", description = ApiResponseTexts.VALIDATION_FAILED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "503", description = UNAVAILABLE, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @Allowed(Action.CONFIGURE_ASSISTANT)
    @PutMapping(path = "/assistant/settings/{slotId}", consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public AssistantSettings saveAssistantModel(
            @Parameter(schema = @Schema(type = "string", allowableValues = {"primary", "fallback"}))
            @PathVariable @Pattern(regexp = SLOT) String slotId,
            @Valid @RequestBody AssistantModelRequest request) {
        return settings(settings.save(ModelSlot.fromPath(slotId), command(request)));
    }

    @Operation(operationId = "removeAssistantModel",
            summary = "Give a slot back to the environment (ADMINISTRATOR)")
    @ApiResponse(responseCode = "200", description = "Removed, or there was nothing to remove", content = @Content(
            mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = AssistantSettings.class)))
    @Allowed(Action.CONFIGURE_ASSISTANT)
    @DeleteMapping(path = "/assistant/settings/{slotId}", produces = MediaType.APPLICATION_JSON_VALUE)
    public AssistantSettings removeAssistantModel(
            @Parameter(schema = @Schema(type = "string", allowableValues = {"primary", "fallback"}))
            @PathVariable @Pattern(regexp = SLOT) String slotId) {
        return settings(settings.remove(ModelSlot.fromPath(slotId)));
    }

    @Operation(operationId = "testAssistantModel", summary = "Send one test request to a model (ADMINISTRATOR)")
    @ApiResponse(responseCode = "200", description = "Whether the model answered", content = @Content(
            mediaType = MediaType.APPLICATION_JSON_VALUE,
            schema = @Schema(implementation = AssistantModelTestResult.class)))
    @ApiResponse(responseCode = "422", description = ApiResponseTexts.VALIDATION_FAILED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @Allowed(Action.CONFIGURE_ASSISTANT)
    @PostMapping(path = "/assistant/settings/{slotId}/test", consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public AssistantModelTestResult testAssistantModel(
            @Parameter(schema = @Schema(type = "string", allowableValues = {"primary", "fallback"}))
            @PathVariable @Pattern(regexp = SLOT) String slotId,
            @Valid @RequestBody AssistantModelRequest request) {
        ModelSettingsService.TestResult r = settings.test(ModelSlot.fromPath(slotId), command(request));
        return new AssistantModelTestResult(r.ok(), r.model(), r.latencyMs(), r.error(), r.detail());
    }

    private static ModelSettingsService.SaveCommand command(AssistantModelRequest r) {
        return new ModelSettingsService.SaveCommand(ModelProvider.valueOf(r.provider()), r.baseUrl(), r.model(),
                r.apiKey(), r.reasoningEffort(), r.inputUsdPerMillion(), r.outputUsdPerMillion());
    }

    private static AssistantSettings settings(ModelSettingsService.SettingsView v) {
        return new AssistantSettings(v.enabled(), v.keysCanBeStored(), v.models().stream()
                .map(s -> new AssistantModelSetting(s.slot().name(), s.source().name(),
                        s.provider() == null ? null : s.provider().name(), s.baseUrl(), s.model(), s.keySet(),
                        s.keyHint(), s.keyUnreadable(), s.reasoningEffort(), s.inputUsdPerMillion(),
                        s.outputUsdPerMillion(), s.updatedAt()))
                .toList(),
                Arrays.stream(ModelProvider.values())
                        .map(p -> new AssistantProvider(p.name(), p.label(), p.baseUrl())).toList());
    }
}
