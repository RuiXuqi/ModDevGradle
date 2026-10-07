package net.neoforged.moddevgradle.mcpforge.internal;

import java.io.File;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import net.neoforged.moddevgradle.dsl.InternalModelHelper;
import net.neoforged.moddevgradle.internal.PrepareRun;
import net.neoforged.moddevgradle.mcpforge.dsl.McpForgeExtension;
import net.neoforged.moddevgradle.mcpforge.dsl.McpForgeMixinExtension;
import org.gradle.api.Project;
import org.gradle.api.file.FileCollection;
import org.gradle.api.provider.Provider;
import org.gradle.api.tasks.SourceSet;

/**
 * How a run of the selected platform is set up: the launch environment its loader reads, the Mixin wiring, the mod and
 * launch paths it discovers code on, and the coremods it has to load.
 */
final class PlatformRuns {
    private PlatformRuns() {}

    static void configure(
            Project project,
            ResolvedMcpPlatform profile,
            McpForgeExtension extension,
            McpForgeMixinExtension mixin,
            McpMappingArtifacts mappings,
            FileCollection runtimeModClasspath,
            Provider<String> discoveredCoremods,
            Set<SourceSet> moddingSourceSets) {
        var versionCapabilities = profile.versionCapabilities();
        var mixinConfigSystemProperty = profile.mixin().configSystemProperty();
        var usesAppleLwjgl2Replacement = profile.nativeProfile().configuresLegacyLwjgl2Natives()
                && Lwjgl2Natives.shouldUseAppleNativeReplacement(
                        versionCapabilities.minecraftVersion(), System.getProperty("os.name"), System.getProperty("os.arch"));
        // Null unless the platform needs the legacy Forge 1.12.2 launch environment.
        var forge1122RunProfile = profile.forge1122RunProfile();
        var requiresNativeLibraryPath = RunNativeLibraries.requiresNativeLibraryPath(profile);

        colocateModResources(profile, moddingSourceSets);

        extension.getRuns().configureEach(run -> {
            // Old BSL versions before 2022 did not export any packages, blocking DevLaunch from the main method.
            if (versionCapabilities.javaVersion() > 8) {
                run.getJvmArguments().addAll("--add-exports", "cpw.mods.bootstraplauncher/cpw.mods.bootstraplauncher=ALL-UNNAMED");
            }
            if (forge1122RunProfile != null) {
                run.getSystemProperties().put("fml.ignorePatchDiscrepancies", "true");
                run.getSystemProperties().put("fml.ignoreInvalidMinecraftCertificates", "true");

                // Set the legacy launch environment variables directly via Providers.
                // These are what launchwrapper/FML/legacydev read at runtime (MOD_CLASSES is set by the workflow).
                run.getEnvironment().put("FORGE_GROUP", forge1122RunProfile.forgeGroup());
                run.getEnvironment().put("FORGE_VERSION", forge1122RunProfile.forgeVersion());
                run.getEnvironment().put("MC_VERSION", versionCapabilities.minecraftVersion());
                run.getEnvironment().put("mainClass", "net.minecraft.launchwrapper.Launch");
                run.getEnvironment().put("tweakClass", run.getType().map(t -> "server".equals(t)
                        ? "net.minecraftforge.fml.common.launcher.FMLServerTweaker"
                        : "net.minecraftforge.fml.common.launcher.FMLTweaker"));
                run.getEnvironment().put("nativesDirectory",
                        run.getGameDirectory().map(d -> d.dir("natives").getAsFile().getAbsolutePath()));
                run.getEnvironment().put("MCP_TO_SRG", mappings.intermediateToNamedPath().map(f -> f.getAsFile().getAbsolutePath()));
                run.getEnvironment().put("MCP_MAPPINGS", mappings.mappingsCsvPath().map(f -> f.getAsFile().getAbsolutePath()));
                // The asset index and directory only become known once NFRT has written the asset properties file, which
                // it does while the build is executing. Pass the ForgeGradle placeholders on instead: the consumers of
                // the run environment declare that file as a task input and resolve them there.
                run.getEnvironment().put("assetIndex", "{asset_index}");
                run.getEnvironment().put("assetDirectory", "{assets_root}");
            }

            // Mixin needs the intermediate (SRG) -> named (MCP) mapping file in SRG (TSRG is not supported) to be able
            // to ignore the refmaps of dependency mods. It does not make this mod's own refmap usable in development,
            // which is why the refmap never reaches a development classpath; see McpForgeMixinExtension#add.
            run.getSystemProperties().put("mixin.env.remapRefMap", "true");
            run.getSystemProperties().put("mixin.env.refMapRemappingFile",
                    mappings.intermediateToNamedPath().map(f -> f.getAsFile().getAbsolutePath()));

            if (mixinConfigSystemProperty != null) {
                run.getSystemProperties().putAll(mixin.getConfigs().map(configs -> configs.isEmpty()
                        ? Map.of()
                        : Map.of(mixinConfigSystemProperty, String.join(",", configs))));
            } else {
                run.getProgramArguments().addAll(mixin.getConfigs().map(cfgs -> cfgs.stream()
                        .flatMap(config -> Stream.of("--mixin.config", config))
                        .toList()));
            }

            if (requiresNativeLibraryPath) {
                var inheritedNativeLibraryPath = System.getProperty("java.library.path");
                var nativeLibraryPath = run.getGameDirectory()
                        .map(dir -> dir.dir("natives"))
                        .map(directory -> inheritedNativeLibraryPath == null || inheritedNativeLibraryPath.isBlank()
                                ? directory.getAsFile().getAbsolutePath()
                                : directory.getAsFile().getAbsolutePath() + File.pathSeparator + inheritedNativeLibraryPath);
                run.getSystemProperties().putAll(run.getType().zip(
                        nativeLibraryPath,
                        (runType, path) -> isClientRunType(runType) ? Map.of("java.library.path", path) : Map.of()));
            }

            if (profile.runtimeModsOnDiscoveryPath()) {
                run.getAdditionalDiscoveryPaths().from(runtimeModClasspath);
            }
            if (profile.mixinResourcesOnLaunchClasspath()) {
                run.getAdditionalLaunchPaths().from(mixin.getEarlyRunClasspath());
            }

            var prepareRun = project.getTasks().named(InternalModelHelper.nameOfRun(run, "prepare", "run"), PrepareRun.class);
            if (usesAppleLwjgl2Replacement) {
                // The Apple Silicon LWJGL2 replacement does not require running on the first thread.
                prepareRun.configure(task -> task.getSuppressXStartOnFirstThread().set(true));
            }
            if (profile.dependencyCoremods().enabled()) {
                prepareRun.configure(task -> task.getSystemProperties()
                        .set(Coremods.mergeIntoSystemProperties(discoveredCoremods, run.getSystemProperties())));
            }
        });
    }

    /**
     * FML before 1.13 only loads a mod's resources from the source directory of its {@code @Mod} class, so Gradle's
     * split output (classes in one directory, resources in another) leaves assets, {@code mcmod.info} and lang files
     * missing at runtime. Point the resources at the classes directory for the source sets that carry mods.
     *
     * <p>This is a property of the source set layout the loader demands, not of any single run, so it happens once for
     * the source sets modding was enabled for rather than from a run callback. Cleanroom keeps mod outputs off the
     * launch classpath and hands them to its own discovery instead, so it needs the two directories kept apart.
     */
    private static void colocateModResources(ResolvedMcpPlatform profile, Set<SourceSet> moddingSourceSets) {
        if (profile.forge1122RunProfile() == null || profile.runtimeClasspath().excludesModOutputs()) {
            return;
        }
        for (var sourceSet : moddingSourceSets) {
            sourceSet.getOutput().setResourcesDir(sourceSet.getJava().getDestinationDirectory());
        }
    }

    /** Run types that launch a client-like game, and therefore need natives and the macOS workarounds. */
    static boolean isClientRunType(String runType) {
        return runType.equals("client") || runType.equals("data") || runType.equals("clientData");
    }
}
