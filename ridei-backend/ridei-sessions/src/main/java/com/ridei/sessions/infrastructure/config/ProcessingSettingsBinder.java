package com.ridei.sessions.infrastructure.config;

import java.lang.reflect.Constructor;
import java.lang.reflect.RecordComponent;

import org.springframework.core.env.Environment;

import com.ridei.sessions.domain.model.ProcessingSettings;

/**
 * Llegeix {@code sessions.processing.<camp-en-kebab-case>} per a cada component de
 * {@link ProcessingSettings}; el que no hi és agafa el valor de {@link ProcessingSettings#defaults()}.
 * Així el domini no depèn de Spring.
 */
final class ProcessingSettingsBinder {

    static final String PREFIX = "sessions.processing.";

    private ProcessingSettingsBinder() {}

    static ProcessingSettings bind(Environment environment) {
        ProcessingSettings defaults = ProcessingSettings.defaults();
        RecordComponent[] components = ProcessingSettings.class.getRecordComponents();
        Class<?>[] types = new Class<?>[components.length];
        Object[] values = new Object[components.length];
        try {
            for (int i = 0; i < components.length; i++) {
                RecordComponent component = components[i];
                types[i] = component.getType();
                Object fallback = component.getAccessor().invoke(defaults);
                values[i] = environment.getProperty(PREFIX + kebab(component.getName()), boxed(component.getType()), fallback);
            }
            Constructor<ProcessingSettings> constructor = ProcessingSettings.class.getDeclaredConstructor(types);
            return constructor.newInstance(values);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot read sessions.processing settings", e);
        }
    }

    static String kebab(String camel) {
        return camel.replaceAll("([a-z0-9])([A-Z])", "$1-$2").toLowerCase(java.util.Locale.ROOT);
    }

    @SuppressWarnings("unchecked")
    private static <T> Class<T> boxed(Class<?> type) {
        if (type == long.class) return (Class<T>) Long.class;
        if (type == int.class) return (Class<T>) Integer.class;
        if (type == double.class) return (Class<T>) Double.class;
        if (type == boolean.class) return (Class<T>) Boolean.class;
        return (Class<T>) type;
    }
}
