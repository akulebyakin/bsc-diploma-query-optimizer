package io.github.akulebyakin.qopt.api.testsupport;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;

/** Detached entities as JPA would load them, for unit tests (entities have no public no-argument constructor). */
public final class Entities {

    private Entities() {
    }

    /** A new instance through the JPA constructor, with the given fields set (name, value, name, value, ...). */
    public static <T> T entity(Class<T> type, Object... fieldsAndValues) {
        try {
            Constructor<T> constructor = type.getDeclaredConstructor();
            constructor.setAccessible(true);
            T entity = constructor.newInstance();
            for (int i = 0; i + 1 < fieldsAndValues.length; i += 2) {
                Field field = type.getDeclaredField((String) fieldsAndValues[i]);
                field.setAccessible(true);
                field.set(entity, fieldsAndValues[i + 1]);
            }
            return entity;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }
}
