package io.github.akulebyakin.qopt.api.user.web;

import java.time.ZoneOffset;

import io.github.akulebyakin.qopt.api.ApiPaths;
import io.github.akulebyakin.qopt.api.ApiResponseTexts;
import io.github.akulebyakin.qopt.api.security.Action;
import io.github.akulebyakin.qopt.api.security.Allowed;
import io.github.akulebyakin.qopt.api.user.service.OwnProfile;
import io.github.akulebyakin.qopt.api.user.service.ProfileView;
import io.github.akulebyakin.qopt.api.user.web.dto.Profile;
import io.github.akulebyakin.qopt.api.user.web.dto.ProfileUpdate;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Operations {@code getProfile} and {@code updateProfile}: the own account of every signed-in user (ADR 0055). */
@RestController
@RequestMapping(ApiPaths.V1)
@Tag(name = "session")
public class ProfileController {

    private final OwnProfile profile;

    public ProfileController(OwnProfile profile) {
        this.profile = profile;
    }

    @Operation(operationId = "getProfile", summary = "The own account")
    @ApiResponse(responseCode = "200", description = "The own account", content = @Content(
            mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = Profile.class)))
    @ApiResponse(responseCode = "401", description = ApiResponseTexts.UNAUTHORIZED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "403", description = ApiResponseTexts.FORBIDDEN, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @Allowed(Action.MANAGE_OWN_PROFILE)
    @GetMapping(path = "/profile", produces = MediaType.APPLICATION_JSON_VALUE)
    public Profile getProfile() {
        return toProfile(profile.get());
    }

    @Operation(operationId = "updateProfile", summary = "Change the own name")
    @ApiResponse(responseCode = "200", description = "The name is changed", content = @Content(
            mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = Profile.class)))
    @ApiResponse(responseCode = "401", description = ApiResponseTexts.UNAUTHORIZED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "403", description = ApiResponseTexts.FORBIDDEN, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "422", description = ApiResponseTexts.VALIDATION_FAILED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @Allowed(Action.MANAGE_OWN_PROFILE)
    @PatchMapping(path = "/profile", consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public Profile updateProfile(@Valid @RequestBody ProfileUpdate update) {
        return toProfile(profile.rename(update.fullName()));
    }

    static Profile toProfile(ProfileView view) {
        return new Profile(view.id(), view.fullName(), view.email(), view.roles(),
                view.lastSignInAt() == null ? null : view.lastSignInAt().atOffset(ZoneOffset.UTC));
    }
}
