package io.github.akulebyakin.qopt.api.session.web;

import io.github.akulebyakin.qopt.api.ApiPaths;
import io.github.akulebyakin.qopt.api.security.OpenToGuests;
import io.github.akulebyakin.qopt.api.session.service.SessionService;
import io.github.akulebyakin.qopt.api.session.web.dto.CurrentUserInfo;
import io.github.akulebyakin.qopt.commons.reference.PlatformRole;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Operation {@code getSession}: asked once when the application starts. A guest is the normal case and gets 204, not
 * 401 (contract). Sign-in and sign-out are outside the API ({@code /oauth2/authorization/keycloak},
 * {@code POST /logout}).
 */
@RestController
@RequestMapping(ApiPaths.V1)
@Tag(name = "session")
public class SessionController {

    private final SessionService sessions;

    public SessionController(SessionService sessions) {
        this.sessions = sessions;
    }

    @SecurityRequirements
    @Operation(operationId = "getSession", summary = "Current user",
            description = "Asked once when the application starts. A guest is the normal case, not an error, so it "
                    + "gets 204.")
    @ApiResponse(responseCode = "200", description = "Signed in",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = CurrentUserInfo.class)))
    @ApiResponse(responseCode = "204", description = "Not signed in (guest); the client shows SCR-01",
            content = @Content)
    @GetMapping(path = "/session", produces = MediaType.APPLICATION_JSON_VALUE)
    @OpenToGuests
    public ResponseEntity<CurrentUserInfo> getSession() {
        return sessions.currentProfile()
                .map(profile -> ResponseEntity.ok(new CurrentUserInfo(profile.id(), profile.displayName(),
                        profile.email(), profile.roles().stream().map(PlatformRole::valueOf).toList(), null)))
                .orElseGet(() -> ResponseEntity.noContent().build());
    }
}
