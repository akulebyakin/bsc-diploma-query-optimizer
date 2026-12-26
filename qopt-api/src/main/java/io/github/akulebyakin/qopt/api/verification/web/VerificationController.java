package io.github.akulebyakin.qopt.api.verification.web;

import io.github.akulebyakin.qopt.api.ApiPaths;
import java.util.List;
import java.util.Map;

import io.github.akulebyakin.qopt.api.ApiResponseTexts;
import io.github.akulebyakin.qopt.api.PageInfo;
import io.github.akulebyakin.qopt.api.error.ApiException;
import io.github.akulebyakin.qopt.api.error.FieldErrorCode;
import io.github.akulebyakin.qopt.api.error.ProblemFactory;
import io.github.akulebyakin.qopt.api.error.ProblemFactory.FieldErrorItem;
import io.github.akulebyakin.qopt.api.security.Action;
import io.github.akulebyakin.qopt.api.security.Allowed;
import io.github.akulebyakin.qopt.api.verification.service.StartRequest;
import io.github.akulebyakin.qopt.api.verification.service.VerificationService;
import io.github.akulebyakin.qopt.api.verification.web.dto.StartVerificationRequest;
import io.github.akulebyakin.qopt.api.verification.web.dto.VerificationInfo;
import io.github.akulebyakin.qopt.api.verification.web.dto.VerificationList;
import io.github.akulebyakin.qopt.api.verification.web.dto.VerificationOptionsInfo;
import io.github.akulebyakin.qopt.api.verification.web.dto.VerificationPatch;
import io.github.akulebyakin.qopt.api.verification.web.dto.VerificationResultInfo;
import io.github.akulebyakin.qopt.commons.error.ErrorCode;
import io.github.akulebyakin.qopt.commons.reference.VerificationStatus;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Verification operations of {@code docs/api/openapi.yaml} (step B10): {@code getVerificationOptions},
 * {@code startVerification}, {@code listVerifications}, {@code getVerification}, {@code cancelVerification}
 * ({@code PATCH /verifications/{id}}, ADR 0021) and {@code getVerificationResult}. Role rules of UX spec 3.3 through
 * {@link Allowed}; "cancel own vs any" is decided by the service with the caller's {@link Action} rights.
 */
@RestController
@RequestMapping(ApiPaths.V1)
@Tag(name = "verifications")
public class VerificationController {

    private final VerificationService verifications;

    public VerificationController(VerificationService verifications) {
        this.verifications = verifications;
    }

    @Operation(operationId = "getVerificationOptions", summary = "Prefilled values for the Verify form (SCR-07)")
    @ApiResponse(responseCode = "200", description = "Options", content = @Content(
            mediaType = MediaType.APPLICATION_JSON_VALUE,
            schema = @Schema(implementation = VerificationOptionsInfo.class)))
    @ApiResponse(responseCode = "401", description = ApiResponseTexts.UNAUTHORIZED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "404", description = ApiResponseTexts.NOT_FOUND, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @Allowed(Action.VIEW)
    @GetMapping(path = "/suggestions/{suggestionId}/verification-options",
            produces = MediaType.APPLICATION_JSON_VALUE)
    public VerificationOptionsInfo getVerificationOptions(@PathVariable long suggestionId) {
        return VerificationMapper.toInfo(verifications.options(suggestionId));
    }

    @Operation(operationId = "startVerification",
            summary = "Start a verification (SCR-07; DEVELOPER, TECH_LEAD or DBA)")
    @ApiResponse(responseCode = "201", description = "Queued", content = @Content(
            mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = VerificationInfo.class)))
    @ApiResponse(responseCode = "401", description = ApiResponseTexts.UNAUTHORIZED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "403", description = "Role missing (code `FORBIDDEN`, ERR-08)", content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "404", description = ApiResponseTexts.NOT_FOUND, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "409",
            description = "Already queued or running (code `VERIFICATION_RUNNING` with `runningVerificationId`, "
                    + "ERR-06)",
            content = @Content(mediaType = ApiResponseTexts.PROBLEM_JSON,
                    schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "422",
            description = "Field errors (V-07 to V-09), a statement that changes data (code `STATEMENT_CHANGES_DATA`, "
                    + "I-06), no database\ncopy in the project (code `NO_SNAPSHOT`, ERR-05) or no recorded executions in "
                    + "the period (code `NO_WORKLOAD`,\nERR-07)\n",
            content = @Content(mediaType = ApiResponseTexts.PROBLEM_JSON,
                    schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @Allowed(Action.START_VERIFICATION)
    @PostMapping(path = "/suggestions/{suggestionId}/verifications", consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public VerificationInfo startVerification(@PathVariable long suggestionId,
            @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true)
            @Valid @RequestBody StartVerificationRequest request) {
        return VerificationMapper.toInfo(verifications.start(suggestionId,
                new StartRequest(request.snapshotId(), request.workloadId(), request.repetitions(),
                        request.scenarioVersionId())));
    }

    @Operation(operationId = "listVerifications", summary = "Verifications (SCR-11)")
    @ApiResponse(responseCode = "200", description = "Verifications, newest first", content = @Content(
            mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = VerificationList.class)))
    @ApiResponse(responseCode = "401", description = ApiResponseTexts.UNAUTHORIZED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "404", description = ApiResponseTexts.NOT_FOUND, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "422", description = ApiResponseTexts.VALIDATION_FAILED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @Allowed(Action.VIEW)
    @GetMapping(path = "/projects/{projectId}/verifications", produces = MediaType.APPLICATION_JSON_VALUE)
    public VerificationList listVerifications(@PathVariable long projectId,
            @Parameter(description = "Page number, from 0")
            @RequestParam(defaultValue = "0") @Min(0) @Max(PageInfo.MAX_PAGE) int page,
            @Parameter(description = "Items per page")
            @RequestParam(defaultValue = "50") @Min(1) @Max(PageInfo.MAX_SIZE) int size) {
        return VerificationMapper.toInfo(verifications.list(projectId, page, size));
    }

    @Operation(operationId = "getVerification", summary = "Status and progress, polled every 5 seconds (SCR-08)")
    @ApiResponse(responseCode = "200", description = "Verification", content = @Content(
            mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = VerificationInfo.class)))
    @ApiResponse(responseCode = "401", description = ApiResponseTexts.UNAUTHORIZED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "404", description = ApiResponseTexts.NOT_FOUND, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @Allowed(Action.VIEW)
    @GetMapping(path = "/verifications/{verificationId}", produces = MediaType.APPLICATION_JSON_VALUE)
    public VerificationInfo getVerification(@PathVariable long verificationId) {
        return VerificationMapper.toInfo(verifications.get(verificationId));
    }

    @Operation(operationId = "cancelVerification", summary = "Cancel a queued verification (C-03)",
            description = "The only change allowed is the status `CANCELLED` (ADR 0021). Only a QUEUED job can be "
                    + "cancelled; a job that\nhas started gives 409 `VERIFICATION_NOT_CANCELLABLE`. The person who "
                    + "started the verification or a\nTECH_LEAD may cancel it (UX spec 3.3); others get 403.\n")
    @ApiResponse(responseCode = "200", description = "Cancelled", content = @Content(
            mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = VerificationInfo.class)))
    @ApiResponse(responseCode = "401", description = ApiResponseTexts.UNAUTHORIZED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "403", description = ApiResponseTexts.FORBIDDEN, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "404", description = ApiResponseTexts.NOT_FOUND, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "409",
            description = "The verification is no longer queued (code `VERIFICATION_NOT_CANCELLABLE`)",
            content = @Content(mediaType = ApiResponseTexts.PROBLEM_JSON,
                    schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "422", description = ApiResponseTexts.VALIDATION_FAILED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @Allowed(Action.CANCEL_OWN_VERIFICATION)
    @PatchMapping(path = "/verifications/{verificationId}", consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public VerificationInfo cancelVerification(@PathVariable long verificationId,
            @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true)
            @Valid @RequestBody VerificationPatch patch, @Parameter(hidden = true) Authentication caller) {
        if (patch.status() != VerificationStatus.CANCELLED) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "only CANCELLED may be set",
                    Map.of(ProblemFactory.FIELD_ERRORS, List.of(new FieldErrorItem("status", FieldErrorCode.FORMAT))));
        }
        boolean mayCancelAny = Action.CANCEL_ANY_VERIFICATION.allows(caller.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority).toList());
        return VerificationMapper.toInfo(verifications.cancel(verificationId, mayCancelAny));
    }

    @Operation(operationId = "getVerificationResult",
            summary = "Verdict, numbers and evidence of a finished verification (SCR-09)")
    @ApiResponse(responseCode = "200", description = "Result", content = @Content(
            mediaType = MediaType.APPLICATION_JSON_VALUE,
            schema = @Schema(implementation = VerificationResultInfo.class)))
    @ApiResponse(responseCode = "401", description = ApiResponseTexts.UNAUTHORIZED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "404", description = ApiResponseTexts.NOT_FOUND, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @Allowed(Action.VIEW)
    @GetMapping(path = "/verifications/{verificationId}/result", produces = MediaType.APPLICATION_JSON_VALUE)
    public VerificationResultInfo getVerificationResult(@PathVariable long verificationId) {
        return VerificationMapper.toInfo(verifications.result(verificationId));
    }
}
