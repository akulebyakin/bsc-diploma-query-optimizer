package io.github.akulebyakin.qopt.api.user.web;

import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;

import io.github.akulebyakin.qopt.api.error.ApiException;
import io.github.akulebyakin.qopt.api.error.FieldErrorCode;
import io.github.akulebyakin.qopt.api.error.ProblemFactory;

import io.github.akulebyakin.qopt.api.user.service.NewUser;
import io.github.akulebyakin.qopt.api.user.service.UserPage;
import io.github.akulebyakin.qopt.api.user.service.UserView;
import io.github.akulebyakin.qopt.api.user.web.dto.AddUserRequest;
import io.github.akulebyakin.qopt.api.PageInfo;
import io.github.akulebyakin.qopt.api.user.web.dto.User;
import io.github.akulebyakin.qopt.api.user.web.dto.UserList;
import io.github.akulebyakin.qopt.api.user.web.dto.UserPatch;
import io.github.akulebyakin.qopt.commons.error.ErrorCode;

/** Maps between the contract's DTOs and the service records of user administration (hand-written, ADR 0021). */
final class UserMapper {

    private UserMapper() {
    }

    static User toUser(UserView view) {
        return new User(view.id(), view.displayName(), view.email(), view.roles(), view.active(),
                view.lastSignInAt() == null ? null : view.lastSignInAt().atOffset(ZoneOffset.UTC));
    }

    static UserList toList(UserPage page) {
        return new UserList(page.items().stream().map(UserMapper::toUser).toList(),
                new PageInfo(page.number(), page.size(), page.totalElements(), page.totalPages()));
    }

    /**
     * Refuses members of {@code UserPatch} other than {@code active} ({@code additionalProperties: false}).
     *
     * @throws ApiException {@code VALIDATION_FAILED} with {@code FORMAT} on the first other member, in name order
     */
    static void refuseOtherMembers(UserPatch patch) {
        patch.otherMembers().keySet().stream().sorted().findFirst().ifPresent(name -> {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "only active may be changed",
                    Map.of(ProblemFactory.FIELD_ERRORS,
                            List.of(new ProblemFactory.FieldErrorItem(name, FieldErrorCode.FORMAT))));
        });
    }

    static NewUser toNewUser(AddUserRequest request) {
        return new NewUser(request.email(), request.fullName(), Set.copyOf(request.roles()), request.temporaryPassword());
    }
}
