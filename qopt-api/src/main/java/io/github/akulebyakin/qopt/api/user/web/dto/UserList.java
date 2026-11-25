package io.github.akulebyakin.qopt.api.user.web.dto;

import java.util.List;

import io.github.akulebyakin.qopt.api.PageInfo;
import io.swagger.v3.oas.annotations.media.Schema;

/** Schema {@code UserList}: one page of users. */
@Schema(name = "UserList")
public record UserList(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<User> items,
        PageInfo page) {
}
