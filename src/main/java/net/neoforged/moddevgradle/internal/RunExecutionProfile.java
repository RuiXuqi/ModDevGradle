package net.neoforged.moddevgradle.internal;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

/** Runtime choices shared by Gradle, IDE, and generated launch adapters. */
@ApiStatus.Internal
public record RunExecutionProfile(
        RunClasspathProfile classpath,
        @Nullable Integer fixedJavaVersion) {
    public static RunExecutionProfile projectToolchain(RunClasspathProfile classpath) {
        return new RunExecutionProfile(classpath, null);
    }

    boolean usesProjectToolchain() {
        return fixedJavaVersion == null;
    }
}
