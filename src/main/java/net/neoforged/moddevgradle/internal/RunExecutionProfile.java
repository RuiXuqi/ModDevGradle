package net.neoforged.moddevgradle.internal;

import java.util.Objects;
import org.jetbrains.annotations.Nullable;

/** Runtime choices shared by Gradle, IDE, and generated launch adapters. */
public record RunExecutionProfile(
        RunClasspathLayout classpathLayout,
        @Nullable Integer fixedJavaVersion) {
    public RunExecutionProfile {
        Objects.requireNonNull(classpathLayout, "classpathLayout");
        if (fixedJavaVersion != null && fixedJavaVersion <= 0) {
            throw new IllegalArgumentException("Fixed runtime Java version must be positive");
        }
    }

    public static RunExecutionProfile projectToolchain(RunClasspathLayout classpathLayout) {
        return new RunExecutionProfile(classpathLayout, null);
    }

    boolean usesProjectToolchain() {
        return fixedJavaVersion == null;
    }
}
