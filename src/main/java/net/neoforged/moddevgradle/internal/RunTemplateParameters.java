package net.neoforged.moddevgradle.internal;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import org.gradle.api.provider.Provider;

/** Values produced by a platform workflow for placeholders in a userdev run environment. */
public record RunTemplateParameters(Map<String, Provider<String>> values) {
    public RunTemplateParameters {
        values = Collections.unmodifiableMap(new LinkedHashMap<>(values));
        values.forEach((placeholder, value) -> {
            if (placeholder.isBlank()) {
                throw new IllegalArgumentException("Run-template placeholders must not be blank");
            }
            Objects.requireNonNull(value, "value for " + placeholder);
        });
    }

    public static RunTemplateParameters empty() {
        return new RunTemplateParameters(Map.of());
    }

    boolean isEmpty() {
        return values.isEmpty();
    }
}
