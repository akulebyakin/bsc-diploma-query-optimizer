package io.github.akulebyakin.qopt.api.user.persistence;

import java.util.Optional;
import java.util.UUID;

import io.github.akulebyakin.qopt.commons.reference.PlatformRole;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Access to {@code user_account} with its roles. */
public interface UserAccountRepository extends JpaRepository<UserAccountEntity, Long> {

    /** Account linked to the Keycloak subject, with its roles. */
    @EntityGraph(attributePaths = "roles")
    Optional<UserAccountEntity> findByIdpSubject(UUID idpSubject);

    /** Account by id with its roles (own profile). */
    @EntityGraph(attributePaths = "roles")
    @Query("select u from UserAccountEntity u where u.id = :id")
    Optional<UserAccountEntity> findWithRoles(@Param("id") long id);

    /** Account with this e-mail in any letter case (the unique index is on {@code lower(email)}), with its roles. */
    @EntityGraph(attributePaths = "roles")
    @Query("select u from UserAccountEntity u where lower(u.email) = lower(:email)")
    Optional<UserAccountEntity> findByEmailIgnoringCase(@Param("email") String email);

    /** True when at least one active account has the role. */
    @Query("select count(u) > 0 from UserAccountEntity u join u.roles r where u.active = true and r = :role")
    boolean existsActiveWithRole(@Param("role") PlatformRole role);

    /**
     * One page of users for the administration (SCR-13) from {@code v_user_account_masked}: masked e-mail and name,
     * except for the viewer's own row, which shows the own data in clear (docs/database/security.md section 5).
     * Active users first, then by id. One statement for the page and one for the total.
     */
    @Query(value = "select new io.github.akulebyakin.qopt.api.user.persistence.UserRow("
            + "v.id, coalesce(u.fullName, v.fullNameMasked), coalesce(u.email, v.emailMasked), v.active, "
            + "v.lastLoginAt, v.roles) "
            + "from UserAccountMaskedView v left join UserAccountEntity u on u.id = v.id and u.id = :viewer "
            + "order by v.active desc, v.id",
            countQuery = "select count(v) from UserAccountMaskedView v")
    Page<UserRow> findPage(@Param("viewer") long viewerId, Pageable pageable);

    /** One user as {@link #findPage} shows it. */
    @Query("select new io.github.akulebyakin.qopt.api.user.persistence.UserRow("
            + "v.id, coalesce(u.fullName, v.fullNameMasked), coalesce(u.email, v.emailMasked), v.active, "
            + "v.lastLoginAt, v.roles) "
            + "from UserAccountMaskedView v left join UserAccountEntity u on u.id = v.id and u.id = :viewer "
            + "where v.id = :id")
    Optional<UserRow> findRow(@Param("id") long id, @Param("viewer") long viewerId);

    /** Masked name, own e-mail and role codes of one account in one query ({@code GET /session}). */
    @Query("select new io.github.akulebyakin.qopt.api.user.persistence.AccountProfile("
            + "u.id, v.fullNameMasked, u.email, u.active, v.roles) "
            + "from UserAccountEntity u, UserAccountMaskedView v where v.id = u.id and u.id = :id")
    Optional<AccountProfile> findProfile(@Param("id") long id);
}
