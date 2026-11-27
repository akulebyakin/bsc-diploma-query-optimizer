package io.github.akulebyakin.qopt.api.role.web;

import java.util.List;

import io.github.akulebyakin.qopt.api.ApiPaths;
import io.github.akulebyakin.qopt.api.role.service.RoleService;
import io.github.akulebyakin.qopt.api.role.web.dto.RoleInfo;
import io.github.akulebyakin.qopt.api.security.OpenToGuests;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Operation {@code listRoles} of {@code docs/api/openapi.yaml}: the four platform roles from the reference table.
 * Template of a feature controller: DTO records only, mapping by a hand-written mapper, no entity in a signature.
 */
@RestController
@RequestMapping(ApiPaths.V1)
@Tag(name = "users")
public class RoleController {

    private final RoleService roles;

    public RoleController(RoleService roles) {
        this.roles = roles;
    }

    @SecurityRequirements
    @Operation(operationId = "listRoles", summary = "Roles")
    @ApiResponse(responseCode = "200", description = "Roles (reference table `role`)",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    array = @ArraySchema(schema = @Schema(implementation = RoleInfo.class))))
    @OpenToGuests
    @GetMapping(path = "/roles", produces = MediaType.APPLICATION_JSON_VALUE)
    public List<RoleInfo> listRoles() {
        return RoleMapper.toInfos(roles.listRoles());
    }
}
