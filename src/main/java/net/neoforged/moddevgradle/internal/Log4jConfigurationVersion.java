package net.neoforged.moddevgradle.internal;

import org.jetbrains.annotations.ApiStatus;

/**
 * Selects the Log4j system-property namespace and compatible configuration format used by a game version.
 */
@ApiStatus.Internal
public enum Log4jConfigurationVersion {
    LOG4J("log4j.configurationFile"),
    LOG4J2("log4j2.configurationFile");

    private final String configurationFileProperty;

    Log4jConfigurationVersion(String configurationFileProperty) {
        this.configurationFileProperty = configurationFileProperty;
    }

    String configurationFileProperty() {
        return configurationFileProperty;
    }
}
