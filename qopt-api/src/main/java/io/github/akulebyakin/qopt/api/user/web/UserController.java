package io.github.akulebyakin.qopt.api.user.web;

import java.util.Set;

import io.github.akulebyakin.qopt.api.ApiPaths;
import io.github.akulebyakin.qopt.api.ApiResponseTexts;
import io.github.akulebyakin.qopt.api.PageInfo;
import io.github.akulebyakin.qopt.api.security.Action;
import io.github.akulebyakin.qopt.api.security.Allowed;
import io.github.akulebyakin.qopt.api.user.service.UserAdministration;
import io.github.akulebyakin.qopt.api.user.web.dto.AddUserRequest;
import io.github.akulebyakin.qopt.api.user.web.dto.User;
import io.github.akulebyakin.qopt.api.user.web.dto.UserList;
import io.github.akulebyakin.qopt.api.user.web.dto.UserPatch;
import io.github.akulebyakin.qopt.api.user.web.dto.UserRolesRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Operations {@code listUsers}, {@code addUser}, {@code deactivateUser} ({@code PATCH /users/{userId}}) and
 * {@code setUserRoles} ({@code PUT /users/{userId}/roles}, ADR 0038) of {@code docs/api/openapi.yaml} (SCR-13,
 * ADMINISTRATOR).
 */
@RestController
@RequestMapping(ApiPaths.V1)
@Validated
@Tag(name = "users")
public class UserController {

    private final UserAdministration users;

    public UserController(UserAdministration users) {
        this.users = users;
    }

    @Operation(operationId = "listUsers", summary = "Users (SCR-13, ADMINISTRATOR)")
    @ApiResponse(responseCode = "200", description = "Users", content = @Content(
            mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = UserList.class)))
    @ApiResponse(responseCode = "401", description = ApiResponseTexts.UNAUTHORIZED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "403", description = ApiResponseTexts.FORBIDDEN, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "422", description = ApiResponseTexts.VALIDATION_FAILED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @Allowed(Action.MANAGE_USERS)
    @GetMapping(path = "/users", produces = MediaType.APPLICATION_JSON_VALUE)
    public UserList listUsers(
            @Parameter(description = "Page number, from 0", schema = @Schema(type = "integer", minimum = "0",
                    maximum = "" + PageInfo.MAX_PAGE, defaultValue = "0"))
            @RequestParam(defaultValue = "0") @Min(0) @Max(PageInfo.MAX_PAGE) int page,
            @Parameter(description = "Items per page",
                    schema = @Schema(type = "integer", minimum = "1", maximum = "" + PageInfo.MAX_SIZE, defaultValue = "50"))
            @RequestParam(defaultValue = "50") @Min(1) @Max(PageInfo.MAX_SIZE) int size) {
        return UserMapper.toList(users.listUsers(page, size));
    }

    @Operation(operationId = "addUser", summary = "Add a user (ADMINISTRATOR)")
    @ApiResponse(responseCode = "201", description = "Added", content = @Content(
            mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = User.class)))
    @ApiResponse(responseCode = "401", description = ApiResponseTexts.UNAUTHORIZED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "403", description = ApiResponseTexts.FORBIDDEN, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "409", description = "E-mail used in any letter case (code `EMAIL_TAKEN`, ERR-16)",
            content = @Content(mediaType = ApiResponseTexts.PROBLEM_JSON,
                    schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "422", description = ApiResponseTexts.VALIDATION_FAILED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @Allowed(Action.MANAGE_USERS)
    @PostMapping(path = "/users", consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<User> addUser(@Valid @RequestBody AddUserRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(UserMapper.toUser(users.addUser(UserMapper.toNewUser(request))));
    }

    @Operation(operationId = "deactivateUser",
            summary = "Deactivate a user (C-05, ADMINISTRATOR; not the own account, I-09)",
            description = "The only change allowed is `active` set to false (ADR 0021).")
    @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true, content = @Content(
            mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = UserPatch.class),
            examples = @ExampleObject(value = "{\"active\": false}")))
    @ApiResponse(responseCode = "200", description = "Deactivated", content = @Content(
            mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = User.class)))
    @ApiResponse(responseCode = "401", description = ApiResponseTexts.UNAUTHORIZED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "403", description = ApiResponseTexts.FORBIDDEN, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "404", description = ApiResponseTexts.NOT_FOUND, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "409", description = "Own account (code `OWN_ACCOUNT`)",
            content = @Content(mediaType = ApiResponseTexts.PROBLEM_JSON,
                    schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "422", description = ApiResponseTexts.VALIDATION_FAILED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @Allowed(Action.MANAGE_USERS)
    @PatchMapping(path = "/users/{userId}", consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public User deactivateUser(@Parameter(required = true) @PathVariable long userId,
            @Valid @RequestBody UserPatch patch) {
        UserMapper.refuseOtherMembers(patch);
        return UserMapper.toUser(users.deactivate(userId));
    }

    @Operation(operationId = "setUserRoles",
            summary = "Change the roles of a user (SCR-13, ADMINISTRATOR; the own account keeps ADMINISTRATOR)",
            description = "Replaces the roles; the user's sessions end when they changed (ADR 0038).")
    @ApiResponse(responseCode = "200", description = "The roles are set", content = @Content(
            mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = User.class)))
    @ApiResponse(responseCode = "401", description = ApiResponseTexts.UNAUTHORIZED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "403", description = ApiResponseTexts.FORBIDDEN, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "404", description = ApiResponseTexts.NOT_FOUND, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "409", description = "Own account without ADMINISTRATOR (code `OWN_ACCOUNT`)",
            content = @Content(mediaType = ApiResponseTexts.PROBLEM_JSON,
                    schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "422", description = ApiResponseTexts.VALIDATION_FAILED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @Allowed(Action.MANAGE_USERS)
    @PutMapping(path = "/users/{userId}/roles", consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public User setUserRoles(@Parameter(required = true) @PathVariable long userId,
            @Valid @RequestBody UserRolesRequest request) {
        return UserMapper.toUser(users.setRoles(userId, Set.copyOf(request.roles())));
    }
}
