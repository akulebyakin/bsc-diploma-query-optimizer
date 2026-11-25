package io.github.akulebyakin.qopt.api.role.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.util.List;

import io.github.akulebyakin.qopt.api.role.persistence.RoleEntity;
import io.github.akulebyakin.qopt.api.role.persistence.RoleRepository;
import io.github.akulebyakin.qopt.commons.reference.PlatformRole;

import org.junit.jupiter.api.Test;

class RoleServiceTest {

    @Test
    void rolesAreReturnedInOrderOfRightsWithTheirTexts() throws Exception {
        RoleRepository repository = mock(RoleRepository.class);
        when(repository.findAll()).thenReturn(List.of(
                role(PlatformRole.ADMINISTRATOR, "Administrator", "Manages users"),
                role(PlatformRole.DBA, "DBA", "Registers snapshots"),
                role(PlatformRole.DEVELOPER, "Developer", "Views problems"),
                role(PlatformRole.TECH_LEAD, "Tech lead", "Decides")));

        List<RoleDescription> roles = new RoleService(repository).listRoles();

        assertThat(roles).extracting(RoleDescription::code).containsExactly(PlatformRole.DEVELOPER,
                PlatformRole.TECH_LEAD, PlatformRole.DBA, PlatformRole.ADMINISTRATOR);
        assertThat(roles.getFirst()).isEqualTo(new RoleDescription(PlatformRole.DEVELOPER, "Developer", "Views problems"));
    }

    /** A detached entity as JPA would load it (the entity has no public constructor). */
    static RoleEntity role(PlatformRole code, String name, String description) throws Exception {
        Constructor<RoleEntity> constructor = RoleEntity.class.getDeclaredConstructor();
        constructor.setAccessible(true);
        RoleEntity entity = constructor.newInstance();
        set(entity, "code", code);
        set(entity, "name", name);
        set(entity, "description", description);
        return entity;
    }

    private static void set(Object target, String field, Object value) throws Exception {
        Field f = target.getClass().getDeclaredField(field);
        f.setAccessible(true);
        f.set(target, value);
    }
}
