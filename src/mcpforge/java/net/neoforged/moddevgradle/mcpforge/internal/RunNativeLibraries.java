package net.neoforged.moddevgradle.mcpforge.internal;

import java.util.List;
import java.util.Map;
import net.neoforged.minecraftdependencies.MinecraftDistribution;
import net.neoforged.moddevgradle.dsl.InternalModelHelper;
import net.neoforged.moddevgradle.internal.Branding;
import net.neoforged.moddevgradle.mcpforge.dsl.McpForgeExtension;
import org.gradle.api.Project;
import org.gradle.api.attributes.Usage;
import org.jetbrains.annotations.Nullable;

/**
 * The native libraries of a run and how they get to the game: the MCP-era launchers load them from a directory next to
 * the game directory instead of taking them off the runtime classpath, so they have to be extracted before a run
 * starts.
 */
final class RunNativeLibraries {
    private RunNativeLibraries() {}

    static void configure(Project project, ResolvedMcpPlatform profile, McpForgeExtension extension) {
        if (profile.nativeProfile().configuresLegacyLwjgl2Natives()) {
            // The MinecraftMachina LWJGL2 Apple replacement ships both liblwjgl.dylib and liblwjgl.jnilib.
            // LWJGL2 only loads the jnilib name on macOS, so extract the dylib under the jnilib name (second
            // pass, overwriting) to make sure the arm64 replacement wins over vanilla's x86_64 natives.
            project.getTasks().withType(ExtractNatives.class).configureEach(task -> task.getExtractionOverrides().add(
                    new ExtractNatives.ExtractionOverride(
                            "lwjgl-platform-2.9.4-nightly-20150209-mmachina.2-natives-osx.jar",
                            List.of("liblwjgl.dylib", "openal.dylib"),
                            Map.of("liblwjgl.dylib", "liblwjgl.jnilib"))));
        }

        var versionCapabilities = profile.versionCapabilities();
        var minecraftVersion = versionCapabilities.minecraftVersion();
        var nativeProfile = profile.nativeProfile();
        var usesNativeExtraction = versionCapabilities.legacyClasspath() && nativeProfile.usesNativeExtraction();
        var extractedNativesDependency = extractedNativesDependency(profile);
        var dependencyFactory = project.getDependencyFactory();
        var objects = project.getObjects();

        extension.getRuns().configureEach(run -> {
            var nativeLibraries = project.getConfigurations().create(InternalModelHelper.nameOfRun(run, "", "nativeLibraries"), spec -> {
                spec.setDescription("Contains native libraries that should be extracted for run " + run.getName() + ".");
                spec.setCanBeResolved(true);
                spec.setCanBeConsumed(false);
                spec.shouldResolveConsistentlyWith(project.getConfigurations()
                        .getByName(run.getSourceSet().get().getRuntimeClasspathConfigurationName()));
                spec.attributes(attributes -> {
                    attributes.attribute(
                            MinecraftDistribution.ATTRIBUTE,
                            objects.named(MinecraftDistribution.class, MinecraftDistribution.CLIENT));
                    attributes.attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage.class, Usage.JAVA_RUNTIME));
                });
                if (usesNativeExtraction) {
                    if (nativeProfile.usesVanillaNativeLibraries()) {
                        spec.getDependencies().add(dependencyFactory
                                .create("net.neoforged:minecraft-dependencies:" + minecraftVersion)
                                .capabilities(caps -> caps.requireCapability("net.neoforged:minecraft-dependencies-natives")));
                    }
                    if (nativeProfile.configuresLegacyLwjgl2Natives()) {
                        Lwjgl2Natives.configure(spec, dependencyFactory, minecraftVersion);
                    }
                    if (extractedNativesDependency != null) {
                        spec.getDependencies().add(dependencyFactory.create(extractedNativesDependency)
                                .capabilities(caps -> caps.requireCapability(
                                        CleanroomMetadataTransform.CAPABILITY_GROUP + ":" + CleanroomMetadataTransform.NATIVES_CAPABILITY)));
                    }
                }
            });

            var extractNativesTask = project.getTasks().register(InternalModelHelper.nameOfRun(run, "extract", "natives"), ExtractNatives.class, task -> {
                task.setGroup(Branding.MDG.internalTaskGroup());
                task.setDescription("Extracts native libraries for the " + run.getName() + " Minecraft run.");
                task.getEnabledForRun().set(run.getType().map(runType -> usesNativeExtraction && PlatformRuns.isClientRunType(runType)));
                task.onlyIf(
                        "the run does not launch a client that loads natives from a directory",
                        spec -> ((ExtractNatives) spec).getEnabledForRun().get());
                task.getNativeLibraries().from(nativeLibraries);
                task.getOutputDirectory().set(run.getGameDirectory().map(dir -> dir.dir("natives")));
            });
            project.getTasks().named(InternalModelHelper.nameOfRun(run, "prepare", "run"))
                    .configure(task -> task.dependsOn(extractNativesTask));
        });
    }

    /**
     * Whether the runs of the platform have to point the JVM at the extracted natives explicitly: Cleanroom's launcher
     * does not read the native directory contract itself, so {@code java.library.path} has to name that directory.
     */
    static boolean requiresNativeLibraryPath(ResolvedMcpPlatform profile) {
        return profile.versionCapabilities().legacyClasspath() && extractedNativesDependency(profile) != null;
    }

    /**
     * The platform artifact that carries the natives that have to be extracted, or {@code null} if the platform
     * sources its natives from elsewhere.
     */
    private static @Nullable String extractedNativesDependency(ResolvedMcpPlatform profile) {
        return profile.nativeProfile() == ResolvedMcpPlatform.NativeProfile.RUNTIME_CLASSPATH_WITH_EXTRACTION
                ? ((ResolvedMcpPlatform.LoaderArtifacts) profile.artifacts()).platformDependencyNotation()
                : null;
    }
}
