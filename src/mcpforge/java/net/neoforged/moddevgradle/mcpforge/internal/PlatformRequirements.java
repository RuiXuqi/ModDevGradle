package net.neoforged.moddevgradle.mcpforge.internal;

import org.gradle.api.InvalidUserCodeException;
import org.gradle.api.Project;
import org.gradle.api.plugins.JavaPluginExtension;
import org.gradle.jvm.toolchain.JavaLanguageVersion;
import org.jetbrains.annotations.Nullable;

/**
 * What the selected platform requires of the build: a project Java toolchain its classes can be compiled with. The
 * toolchain minimum is applied as a convention first, so a build that does not pick a toolchain itself still gets a
 * usable one.
 * <p>
 * A platform does not gate the NeoFormRuntime version. MDG defaults NFRT to the build it was released against, and
 * this fork publishes both the plugin and NFRT, so there is no version a platform has to reject: pinning an older
 * NFRT is an explicit opt-out by the build, not a misconfiguration to diagnose.
 */
final class PlatformRequirements {
    private PlatformRequirements() {}

    static void enforce(Project project, ResolvedMcpPlatform profile) {
        enforceProjectJavaToolchain(project, profile.javaProfile());
    }

    private static void enforceProjectJavaToolchain(
            Project project,
            ResolvedMcpPlatform.JavaProfile javaProfile) {
        if (javaProfile.minimumProjectJavaVersion() == 0) {
            return;
        }
        var javaExtension = project.getExtensions().getByType(JavaPluginExtension.class);
        var languageVersion = javaExtension.getToolchain().getLanguageVersion();
        try {
            languageVersion.convention(JavaLanguageVersion.of(javaProfile.minimumProjectJavaVersion()));
        } catch (IllegalStateException e) {
            // We tried our best, but the java version was already resolved and is thus finalized; this can happen when
            // any dependency resolution ran before modding was enabled, since that reads this version for the
            // attributes. The checks below still report whichever version the build ended up with.
        }
        checkProjectJavaVersion(languageVersion.getOrNull(), javaProfile.minimumProjectJavaVersion());
        project.afterEvaluate(ignored -> checkProjectJavaVersion(
                languageVersion.getOrNull(), javaProfile.minimumProjectJavaVersion()));
    }

    /**
     * A toolchain that has no version at all is left to the checks the Java plugin itself makes; only a version that is
     * known and too low is an error here.
     */
    private static void checkProjectJavaVersion(
            @Nullable JavaLanguageVersion languageVersion,
            int minimumProjectJavaVersion) {
        if (languageVersion == null) {
            return;
        }
        var projectJavaVersion = languageVersion.asInt();
        if (projectJavaVersion < minimumProjectJavaVersion) {
            throw new InvalidUserCodeException(
                    "This platform requires the project Java toolchain to use Java %d or newer, but it is configured for Java %d."
                            .formatted(minimumProjectJavaVersion, projectJavaVersion));
        }
    }
}
