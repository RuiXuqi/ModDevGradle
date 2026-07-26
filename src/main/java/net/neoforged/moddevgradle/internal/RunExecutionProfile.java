package net.neoforged.moddevgradle.internal;

import java.util.Objects;
import org.jetbrains.annotations.Nullable;

/** Runtime choices shared by Gradle, IDE, and generated launch adapters. */
public record RunExecutionProfile(
        RunClasspathProfile classpath,
        @Nullable Integer fixedJavaVersion) {
    public RunExecutionProfile {
        Objects.requireNonNull(classpath, "classpath");
        if (fixedJavaVersion != null && fixedJavaVersion <= 0) {
            throw new IllegalArgumentException("Fixed runtime Java version must be positive");
        }
    }

    public static RunExecutionProfile projectToolchain(RunClasspathProfile classpath) {
        return new RunExecutionProfile(classpath, null);
    }

    boolean usesProjectToolchain() {
        return fixedJavaVersion == null;
    }
}
