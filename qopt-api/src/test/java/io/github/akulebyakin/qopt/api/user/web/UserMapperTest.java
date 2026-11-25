package io.github.akulebyakin.qopt.api.user.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import io.github.akulebyakin.qopt.api.error.ApiException;
import io.github.akulebyakin.qopt.api.error.FieldErrorCode;
import io.github.akulebyakin.qopt.api.error.ProblemFactory;
import io.github.akulebyakin.qopt.api.user.service.UserPage;
import io.github.akulebyakin.qopt.api.user.service.UserView;
import io.github.akulebyakin.qopt.api.user.web.dto.AddUserRequest;
import io.github.akulebyakin.qopt.api.user.web.dto.UserList;
import io.github.akulebyakin.qopt.api.user.web.dto.UserPatch;
import io.github.akulebyakin.qopt.commons.error.ErrorCode;
import io.github.akulebyakin.qopt.commons.reference.PlatformRole;

import org.junit.jupiter.api.Test;

class UserMapperTest {

    @Test
    void otherMembersOfThePatchAreRefusedByName() {
        UserPatch patch = new UserPatch(false, Map.of("roles", List.of(), "email", "x"));

        assertThatThrownBy(() -> UserMapper.refuseOtherMembers(patch)).isInstanceOfSatisfying(ApiException.class,
                e -> {
                    assertThat(e.code()).isEqualTo(ErrorCode.VALIDATION_FAILED);
                    assertThat(e.properties().get(ProblemFactory.FIELD_ERRORS)).isEqualTo(List.of(
                            new ProblemFactory.FieldErrorItem("email", FieldErrorCode.FORMAT)));
                });
        assertThatCode(() -> UserMapper.refuseOtherMembers(new UserPatch(false, null))).doesNotThrowAnyException();
    }

    @Test
    void pagesAndUsersAreMappedInUtc() {
        UserView view = new UserView(3L, "D. K.", "d***@example.org", List.of(PlatformRole.DBA), true,
                Instant.parse("2026-11-25T10:00:00Z"));

        UserList list = UserMapper.toList(new UserPage(List.of(view), 0, 50, 1, 1));

        assertThat(list.items().getFirst().lastSignInAt()).hasToString("2026-11-25T10:00Z");
        assertThat(list.page().totalElements()).isEqualTo(1);
        assertThat(UserMapper.toUser(new UserView(4L, "A", "a", List.of(), false, null)).lastSignInAt()).isNull();
    }

    @Test
    void duplicateRolesOfTheRequestCollapse() {
        AddUserRequest request = new AddUserRequest("a@example.org", "A B",
                List.of(PlatformRole.DBA, PlatformRole.DBA), "Temporary-Password-1");

        assertThat(UserMapper.toNewUser(request).roles()).containsExactly(PlatformRole.DBA);
        assertThat(request.toString()).doesNotContain("Temporary", "a@example.org");
    }
}
