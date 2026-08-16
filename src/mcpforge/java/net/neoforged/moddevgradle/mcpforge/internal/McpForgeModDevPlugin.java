package net.neoforged.moddevgradle.mcpforge.internal;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;
import java.util.jar.JarFile;
import java.util.jar.Manifest;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import javax.inject.Inject;
import net.neoforged.minecraftdependencies.MinecraftDependenciesPlugin;
import net.neoforged.moddevgradle.dsl.InternalModelHelper;
import net.neoforged.moddevgradle.internal.ArtifactNamingStrategy;
import net.neoforged.moddevgradle.internal.Branding;
import net.neoforged.moddevgradle.internal.DataFileCollections;
import net.neoforged.moddevgradle.internal.ExtractNatives;
import net.neoforged.moddevgradle.internal.McpToolchainHooks;
import net.neoforged.moddevgradle.internal.ModDevArtifactsWorkflow;
import net.neoforged.moddevgradle.internal.ModDevRunWorkflow;
import net.neoforged.moddevgradle.internal.ModdingDependencies;
import net.neoforged.moddevgradle.internal.RunExecutionProfile;
import net.neoforged.moddevgradle.internal.RunGameTask;
import net.neoforged.moddevgradle.internal.UserDevConfig;
import net.neoforged.moddevgradle.internal.jarjar.JarJarPlugin;
import net.neoforged.moddevgradle.internal.utils.ExtensionUtils;
import net.neoforged.moddevgradle.internal.utils.OperatingSystem;
import net.neoforged.moddevgradle.internal.utils.StringUtils;
import net.neoforged.moddevgradle.legacyforge.dsl.ObfuscationExtension;
import net.neoforged.moddevgradle.legacyforge.internal.LegacyRepositoriesPlugin;
import net.neoforged.moddevgradle.legacyforge.internal.MinecraftMappings;
import net.neoforged.moddevgradle.legacyforge.internal.NonStrictDependencyTransform;
import net.neoforged.moddevgradle.mcpforge.dsl.McpForgeExtension;
import net.neoforged.moddevgradle.mcpforge.dsl.McpForgeModdingSettings;
import net.neoforged.nfrtgradle.CreateMinecraftArtifacts;
import net.neoforged.nfrtgradle.DownloadAssets;
import net.neoforged.nfrtgradle.DownloadedAssetsReference;
import net.neoforged.nfrtgradle.NeoFormRuntimeExtension;
import net.neoforged.nfrtgradle.NeoFormRuntimePlugin;
import org.gradle.api.InvalidUserCodeException;
import org.gradle.api.Plugin;
import org.gradle.api.Project;
import org.gradle.api.artifacts.Configuration;
import org.gradle.api.artifacts.ProjectDependency;
import org.gradle.api.artifacts.dsl.DependencyFactory;
import org.gradle.api.artifacts.dsl.RepositoryHandler;
import org.gradle.api.artifacts.type.ArtifactTypeDefinition;
import org.gradle.api.attributes.Usage;
import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.file.FileCollection;
import org.gradle.api.file.RegularFile;
import org.gradle.api.model.ObjectFactory;
import org.gradle.api.plugins.JavaLibraryPlugin;
import org.gradle.api.plugins.JavaPlugin;
import org.gradle.api.plugins.JavaPluginExtension;
import org.gradle.api.provider.Provider;
import org.gradle.api.tasks.SourceSet;
import org.gradle.api.tasks.SourceSetContainer;
import org.gradle.jvm.tasks.Jar;
import org.gradle.jvm.toolchain.JavaLanguageVersion;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The MCP-based Forge toolchain for 1.12.2 and other legacy versions (plugin id {@code net.neoforged.moddev.mcpforge}).
 *
 * <p>This plugin owns its pipeline independently (it does NOT apply the {@code legacyforge} plugin), reusing legacy's
 * public classes and a set of MCP-specific SPI hooks (LWJGL2 Apple Silicon natives, Forge deobf-data remapping,
 * coremod discovery, launchwrapper Java 8 runtime, pre-1.13 resource merge, SRG refmap).
 */
public class McpForgeModDevPlugin implements Plugin<Project> {
    private static final Logger LOG = LoggerFactory.getLogger(McpForgeModDevPlugin.class);

    public static final String MIXIN_EXTENSION = "mixin";
    public static final String OBFUSCATION_EXTENSION = "obfuscation";
    public static final String MCPFORGE_EXTENSION = "mcpForge";
    static final String CONFIGURATION_COMPILE_MOD_CLASSPATH = "mcpCompileModClasspath";
    static final String CONFIGURATION_RUNTIME_MOD_CLASSPATH = "mcpRuntimeModClasspath";

    public static final String CONFIGURATION_TOOL_ART = "autoRenamingToolRuntime";
    public static final String CONFIGURATION_TOOL_INSTALLERTOOLS = "installerToolsRuntime";
    private static final Pattern NFRT_VERSION_PATTERN = Pattern.compile("^(\\d+)\\.(\\d+)\\.(\\d+)");
    private static final List<String> MOD_DEPENDENCY_PARENT_CONFIGURATIONS = List.of(
            JavaPlugin.IMPLEMENTATION_CONFIGURATION_NAME,
            JavaPlugin.RUNTIME_ONLY_CONFIGURATION_NAME,
            JavaPlugin.COMPILE_ONLY_CONFIGURATION_NAME,
            JavaPlugin.API_CONFIGURATION_NAME,
            JavaPlugin.COMPILE_ONLY_API_CONFIGURATION_NAME);
    private static final List<String> RUNTIME_MOD_DEPENDENCY_PARENT_CONFIGURATIONS = List.of(
            JavaPlugin.IMPLEMENTATION_CONFIGURATION_NAME,
            JavaPlugin.RUNTIME_ONLY_CONFIGURATION_NAME,
            JavaPlugin.API_CONFIGURATION_NAME);

    private final MinecraftMappings namedMappings;
    private final MinecraftMappings srgMappings;

    @Inject
    public McpForgeModDevPlugin(ObjectFactory objectFactory) {
        namedMappings = objectFactory.named(MinecraftMappings.class, MinecraftMappings.NAMED);
        srgMappings = objectFactory.named(MinecraftMappings.class, MinecraftMappings.SRG);
    }

    @Override
    public void apply(Project project) {
        // Base plugins
        project.getPlugins().apply(JavaLibraryPlugin.class);
        project.getPlugins().apply(NeoFormRuntimePlugin.class);
        project.getPlugins().apply(MinecraftDependenciesPlugin.class);
        project.getPlugins().apply(JarJarPlugin.class);

        // Skip applying repositories at the project level if they were already applied at settings level.
        if (!project.getGradle().getPlugins().hasPlugin(LegacyRepositoriesPlugin.class)) {
            project.getPlugins().apply(LegacyRepositoriesPlugin.class);
        } else {
            LOG.info("Not enabling legacy repositories since they were applied at the settings level");
        }

        // Metadata transforms
        // The forge/mcp_config metadata transforms are registered per-version at enable time (see MetadataBootstrap).
        project.getDependencies().getComponents().withModule("net.minecraftforge:forge", LegacyForgeLibraryMetadataRule.class);
        // Legacy Forge upgrades some deps (e.g. log4j2); relax the strict version requirements we can't otherwise fix.
        project.getDependencies().getComponents().withModule("net.neoforged:minecraft-dependencies", NonStrictDependencyTransform.class);

        // Tool configurations
        var depFactory = project.getDependencyFactory();
        var autoRenamingToolRuntime = project.getConfigurations().create(CONFIGURATION_TOOL_ART, spec -> {
            spec.setDescription("The AutoRenamingTool CLI tool");
            spec.setCanBeConsumed(false);
            spec.setCanBeResolved(true);
            spec.setTransitive(false);
            spec.getDependencies().add(depFactory.create("net.neoforged:AutoRenamingTool:2.0.18:all"));
        });
        var installerToolsRuntime = project.getConfigurations().create(CONFIGURATION_TOOL_INSTALLERTOOLS, spec -> {
            spec.setDescription("The InstallerTools CLI tool");
            spec.setCanBeConsumed(false);
            spec.setCanBeResolved(true);
            spec.setTransitive(false);
            spec.getDependencies().add(depFactory.create("net.neoforged.installertools:installertools:4.0.17:fatjar"));
        });

        // Extensions. extraMixinMappings shares mixin-generated mappings with the obfuscation extension.
        var extraMixinMappings = project.files();
        var obf = project.getExtensions().create(OBFUSCATION_EXTENSION, ObfuscationExtension.class, project, autoRenamingToolRuntime, installerToolsRuntime, extraMixinMappings);
        var mixin = project.getExtensions().create(MIXIN_EXTENSION, MixinExtension.class, project, obf.getNamedToSrgMappings(), extraMixinMappings);
        // Defaults matching MixinGradle.
        mixin.getDefaultObfuscationEnv().convention("searge");
        mixin.getQuiet().convention(false);
        mixin.getShowMessageTypes().convention(false);
        mixin.getDisableTargetValidator().convention(false);
        mixin.getDisableTargetExport().convention(false);
        mixin.getDisableOverwriteChecker().convention(false);
        mixin.getLegacyAnnotationProcessorDependenciesEnabled().convention(true);

        configureDependencyRemapping(project);

        var dataFileCollections = DataFileCollections.create(project);
        project.getExtensions().create(
                MCPFORGE_EXTENSION,
                McpForgeExtension.class,
                project,
                dataFileCollections.accessTransformers().extension(),
                dataFileCollections.interfaceInjectionData().extension());
        // Collect Access Transformers declared by dependency jars via their FMLAT manifest (FG2/RFG parity).
        configureDependencyAccessTransformers(project);
    }

    public void enable(Project project, McpForgeModdingSettings settings, McpForgeExtension extension) {
        var depFactory = project.getDependencyFactory();
        var profile = new McpPlatformResolver().resolve(new McpPlatformRequest(
                settings.getNeoForgeVersion(),
                settings.getForgeVersion(),
                settings.getCleanroomVersion(),
                settings.getMcpVersion(),
                settings.getMcpMappings()));
        var versionCapabilities = profile.versionCapabilities();
        validateNeoFormRuntimeSupport(project, profile.neoFormRuntimeRequirement());
        validateProjectJavaToolchain(project, profile.javaProfile());
        // The metadata bootstrap below resolves the userdev/installer archives, so repositories must exist.
        configureRequiredRepositories(project, profile.requiredRepositories());
        configureMetadataTransforms(project, profile);
        var automaticCoremods = createAutomaticCoremods(project, profile);
        FileCollection runtimeModClasspath = profile.behavior().runDiscovery().runtimeModsOnDiscoveryPath()
                ? discoverableRuntimeMods(project)
                : project.files();
        var mixin = ExtensionUtils.getExtension(project, MIXIN_EXTENSION, MixinExtension.class);
        if (profile.kind() == ResolvedMcpPlatform.Kind.CLEANROOM) {
            mixin.enableMixinManifest();
        }
        project.getExtensions().add(
                McpToolchainHooks.EXTENSION_NAME,
                new McpHooks(profile, automaticCoremods, runtimeModClasspath, mixin.getEarlyRunClasspath()));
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
        configureRunTasks(project, profile);
        var platformSetup = createPlatformSetup(depFactory, profile);
        var dependencies = platformSetup.dependencies();
        var artifactNamingStrategy = platformSetup.artifactNamingStrategy();

        var configurations = project.getConfigurations();

        var artifacts = ModDevArtifactsWorkflow.create(
                project,
                settings.getEnabledSourceSets(),
                Branding.MDG,
                extension,
                dependencies,
                artifactNamingStrategy,
                configurations.getByName(DataFileCollections.CONFIGURATION_ACCESS_TRANSFORMERS),
                configurations.getByName(DataFileCollections.CONFIGURATION_INTERFACE_INJECTION_DATA),
                versionCapabilities,
                false, // disableRecompilation is not supported by mcpforge (no-recompile/binary-patch path is not viable for 1.12.2/MCP)
                profile.mcpMappings(),
                Math.max(versionCapabilities.javaVersion(), profile.javaProfile().minimumProjectJavaVersion()),
                profile.javaProfile().toolsJavaVersion(),
                profile.javaProfile().runtimeJavaVersion(),
                profile.requiredRepositories().stream()
                        .filter(ResolvedMcpPlatform.RequiredRepository::usedByNeoFormRuntime)
                        .map(ResolvedMcpPlatform.RequiredRepository::url)
                        .distinct()
                        .toList());

        // Configure the mixin and obfuscation extensions.
        var obf = ExtensionUtils.getExtension(project, OBFUSCATION_EXTENSION, ObfuscationExtension.class);
        var mixinProfile = profile.behavior().mixin();
        mixin.getLegacyAnnotationProcessorDependenciesEnabled()
                .set(mixinProfile.legacyAnnotationProcessorDependenciesEnabled());

        var namedToIntermediate = artifacts.requestAdditionalMinecraftArtifact(
                "namedToIntermediaryMappingSrg", "namedToIntermediate.srg");
        obf.getNamedToSrgMappings().set(namedToIntermediate);
        var intermediateToNamedPath = artifacts.artifactsBuildDir().map(dir -> dir.file("intermediateToNamed.srg"));
        var intermediateToNamed = artifacts.requestAdditionalMinecraftArtifact("intermediaryToNamedMapping", intermediateToNamedPath);
        var intermediateToNamedTsrgPath = artifacts.artifactsBuildDir().map(dir -> dir.file("intermediateToNamed.tsrg"));
        var intermediateToNamedTsrg = artifacts.requestAdditionalMinecraftArtifact(
                "intermediaryToNamedMappingTsrg", intermediateToNamedTsrgPath);
        var mappingsCsvPath = artifacts.artifactsBuildDir().map(dir -> dir.file("intermediateToNamed.zip"));
        var mappingsCsv = artifacts.requestAdditionalMinecraftArtifact("csvMapping", mappingsCsvPath);
        var mixinRuntimeMappingsPath = artifacts.artifactsBuildDir().map(dir -> dir.file(switch (mixinProfile.runtimeMappingFormat()) {
            case SRG -> "intermediateToNamed.srg";
            case TSRG -> "intermediateToNamed.tsrg";
        }));
        obf.getSrgToNamedMappings().set(mappingsCsv);
        var notchToIntermediate = artifacts.requestAdditionalMinecraftArtifact("notchToIntermediaryMapping", "notchToIntermediate.srg");
        if (profile.userdevProfile().suppliesRunEnvironment()) {
            configureUserDevRunEnvironment(
                    project, extension, dependencies, artifacts, intermediateToNamedTsrgPath, mappingsCsvPath);
        }

        // ForgeGradle-2 compatibility: mirror the MCP data into the FG-2 cache layout
        // (~/.gradle/caches/minecraft/de/oceanlabs/mcp/<name>/<version>/) so legacy tooling/scripts that hardcode the
        // FG-2 path keep working. Only done for legacy MCP versions (e.g. 1.12.2).
        if (profile.compatibility().forgeGradle2CacheEnabled()) {
            // Resolve the FG-2 cache base dir at configuration time so the task stays config-cache compatible.
            var mcpCoordinate = profile.mcpMappings();
            if (mcpCoordinate == null) {
                throw new IllegalStateException("FG2 cache compatibility requires MCP mappings");
            }
            var gradleUserHome = project.getGradle().getGradleUserHomeDir().toPath().toAbsolutePath().toString();
            var fg2CacheBase = project.getProviders().provider(() -> {
                var withoutExt = mcpCoordinate.indexOf('@') >= 0 ? mcpCoordinate.substring(0, mcpCoordinate.indexOf('@')) : mcpCoordinate;
                var parts = withoutExt.split(":");
                var name = parts.length > 1 ? parts[1] : "mcp";
                var rawVersion = parts.length > 2 ? parts[2] : "unknown";
                var version = rawVersion.indexOf('-') >= 0 ? rawVersion.substring(0, rawVersion.indexOf('-')) : rawVersion;
                return Path.of(gradleUserHome, "caches", "minecraft", "de", "oceanlabs", "mcp", name, version).toString();
            });
            project.getTasks().register("populateForgeGradleMcpCache", PopulateForgeGradleMcpCache.class, task -> {
                task.setGroup(Branding.MDG.internalTaskGroup());
                task.setDescription("Populates the ForgeGradle-2 MCP cache directory with ModDevGradle's MCP data for legacy-tool compatibility.");
                task.getMcpMappings().set(mcpCoordinate);
                task.getMinecraftVersion().set(versionCapabilities.minecraftVersion());
                task.getCacheBaseDirectory().set(fg2CacheBase);
                task.getCsvMappings().set(mappingsCsv);
                task.getSrgToMcpMappings().set(intermediateToNamed);
                task.getMcpToSrgMappings().set(namedToIntermediate);
                task.getNotchToSrgMappings().set(notchToIntermediate);
            });
            project.getTasks().named("createMinecraftArtifacts", task -> task.finalizedBy("populateForgeGradleMcpCache"));
        }

        var runs = ModDevRunWorkflow.create(
                project,
                Branding.MDG,
                artifacts,
                extension.getRuns(),
                new RunExecutionProfile(
                        profile.runtimeClasspath(), profile.javaProfile().runtimeJavaVersion()));

        // The 1.12.2 Forge splash screen crashes the client on macOS; disable it when preparing client-like runs.
        // This runs after ModDevRunWorkflow.create so the prepare tasks exist for runs registered before enable().
        if (profile.compatibility().legacyForgeSplashWorkaroundEnabled()
                && OperatingSystem.current() == OperatingSystem.MACOS) {
            configureLegacyForgeSplashWorkaround(project, extension);
        }

        extension.getRuns().configureEach(run -> {
            // Old BSL versions before 2022 did not export any packages, blocking DevLaunch from the main method.
            if (versionCapabilities.javaVersion() > 8) {
                run.getJvmArguments().addAll("--add-exports", "cpw.mods.bootstraplauncher/cpw.mods.bootstraplauncher=ALL-UNNAMED");
            }
            if (profile.runProfile() instanceof ResolvedMcpPlatform.Forge1122RunProfile forgeRunProfile) {
                run.getSystemProperties().put("fml.ignorePatchDiscrepancies", "true");
                run.getSystemProperties().put("fml.ignoreInvalidMinecraftCertificates", "true");

                // Set the legacy launch environment variables directly via Providers.
                // These are what launchwrapper/FML/legacydev read at runtime (MOD_CLASSES is set by the workflow).
                run.getEnvironment().put("FORGE_GROUP", forgeRunProfile.forgeGroup());
                run.getEnvironment().put("FORGE_VERSION", forgeRunProfile.forgeVersion());
                run.getEnvironment().put("MC_VERSION", versionCapabilities.minecraftVersion());
                run.getEnvironment().put("mainClass", "net.minecraft.launchwrapper.Launch");
                run.getEnvironment().put("tweakClass", run.getType().map(t -> "server".equals(t)
                        ? "net.minecraftforge.fml.common.launcher.FMLServerTweaker"
                        : "net.minecraftforge.fml.common.launcher.FMLTweaker"));
                run.getEnvironment().put("nativesDirectory",
                        run.getGameDirectory().map(d -> d.dir("natives").getAsFile().getAbsolutePath()));
                run.getEnvironment().put("MCP_TO_SRG", intermediateToNamedPath.map(f -> f.getAsFile().getAbsolutePath()));
                run.getEnvironment().put("MCP_MAPPINGS", mappingsCsvPath.map(f -> f.getAsFile().getAbsolutePath()));
                var assetProps = project.getLayout().getBuildDirectory().file("moddev/minecraft_assets.properties");
                run.getEnvironment().put("assetIndex", assetProps.map(f -> DownloadedAssetsReference.loadProperties(f.getAsFile()).assetIndex()));
                run.getEnvironment().put("assetDirectory", assetProps.map(f -> DownloadedAssetsReference.loadProperties(f.getAsFile()).assetsRoot()));
            }

            if (!versionCapabilities.modLocatorRework()
                    && !profile.runtimeClasspath().excludesModOutputs()) {
                // Pre-1.13 FML only loads a mod's resources from the @Mod class' source directory, so Gradle's split
                // output (classes vs resources) leaves assets/mcmod.info/lang missing at runtime. Colocate them.
                var modSourceSet = run.getSourceSet().get();
                modSourceSet.getOutput().setResourcesDir(modSourceSet.getJava().getDestinationDirectory().get().getAsFile());
            }

            run.getSystemProperties().put("mixin.env.remapRefMap", "true");
            run.getSystemProperties().put("mixin.env.refMapRemappingFile", mixinRuntimeMappingsPath.map(f -> f.getAsFile().getAbsolutePath()));

            if (mixinProfile.configSystemProperty() != null) {
                var configSystemProperty = mixinProfile.configSystemProperty();
                run.getSystemProperties().putAll(mixin.getConfigs().map(configs -> configs.isEmpty()
                        ? Map.of()
                        : Map.of(configSystemProperty, String.join(",", configs))));
            } else {
                run.getProgramArguments().addAll(mixin.getConfigs().map(cfgs -> cfgs.stream()
                        .flatMap(config -> Stream.of("--mixin.config", config))
                        .toList()));
            }
        });

        if (settings.isObfuscateJar()) {
            var reobfJar = obf.reobfuscate(
                    project.getTasks().named(JavaPlugin.JAR_TASK_NAME, Jar.class),
                    project.getExtensions().getByType(SourceSetContainer.class).getByName(SourceSet.MAIN_SOURCE_SET_NAME));

            project.getTasks().named("assemble", assemble -> assemble.dependsOn(reobfJar));
        }

        // Forge expects the mapping csv files on the root classpath.
        artifacts.runtimeDependencies()
                .getDependencies().add(project.getDependencyFactory().create(project.files(mappingsCsv)));

        // Resolve the declared Mixin provider coordinates (mixinProvider DSL) to their raw SRG jars so the
        // RemappingTransform can exempt them from the bundled-spongepowered strip. Resolved lazily.
        var mixinProviderConfig = project.getConfigurations().create("mcpMixinProviders", spec -> {
            spec.setDescription("Mixin provider jars exempt from bundled-spongepowered stripping");
            spec.setCanBeConsumed(false);
            spec.setCanBeResolved(true);
            spec.setTransitive(false);
            spec.getAttributes().attribute(MinecraftMappings.ATTRIBUTE, srgMappings);
        });
        // Defer reading the mixinProvider list to resolution time so the build script can call mixinProvider() before
        // OR after enable().
        mixinProviderConfig.withDependencies(deps -> extension.getMixinProviders().get().forEach(notation -> deps.add(project.getDependencyFactory().create(notation))));

        // The RemappingTransform strips bundled org.spongepowered.asm.* from non-provider jars (post-remap) so an old
        // bundled Mixin can't shadow the declared provider.
        project.getDependencies().registerTransform(RemappingTransform.class, params -> {
            params.parameters(parameters -> {
                obf.configureSrgToNamedOperation(parameters.getRemapOperation());
                parameters.getMixinProviders().from(mixinProviderConfig);
            });
            params.getFrom()
                    .attribute(MinecraftMappings.ATTRIBUTE, srgMappings)
                    .attribute(ArtifactTypeDefinition.ARTIFACT_TYPE_ATTRIBUTE, ArtifactTypeDefinition.JAR_TYPE);
            params.getTo()
                    .attribute(MinecraftMappings.ATTRIBUTE, namedMappings)
                    .attribute(ArtifactTypeDefinition.ARTIFACT_TYPE_ATTRIBUTE, ArtifactTypeDefinition.JAR_TYPE);
        });
    }

    /**
     * Cleanroom-style userdev supplies the legacy launch environment through the run templates in its userdev
     * config. Applies the template environment variables to every run, substituting the placeholders that
     * ForgeGradle historically provided ({@code {asset_index}}, {@code {assets_root}}, {@code {natives}},
     * {@code {mcp_to_srg}} and {@code {mcp_mappings}}).
     */
    private static void configureUserDevRunEnvironment(
            Project project,
            McpForgeExtension extension,
            ModdingDependencies dependencies,
            ModDevArtifactsWorkflow artifacts,
            Provider<RegularFile> intermediateToNamedTsrg,
            Provider<RegularFile> mappingsCsv) {
        var runTypesConfigDependency = dependencies.runTypesConfigDependency();
        var runTemplatesConfig = project.getConfigurations().create("mcpForgeRunTemplatesConfigOnly", spec -> {
            spec.setDescription("Resolves exclusively the userdev JSON for computing run environment variables");
            spec.setCanBeResolved(true);
            spec.setCanBeConsumed(false);
            spec.setTransitive(false);
            if (runTypesConfigDependency != null) {
                spec.getDependencies().add(runTypesConfigDependency.copy());
            }
        });
        var runTemplates = project.files(runTemplatesConfig);
        var assetPropertiesFile = artifacts.downloadAssets().flatMap(DownloadAssets::getAssetPropertiesFile);

        extension.getRuns().configureEach(run -> run.getEnvironment().putAll(project.provider(() -> {
            var runType = run.getType().get();
            var config = UserDevConfig.from(runTemplates.getSingleFile());
            var template = config.runs().get(runType);
            if (template == null) {
                throw new InvalidUserCodeException("Run type '" + runType + "' is not present in the userdev config");
            }

            var assetProperties = DownloadedAssetsReference.loadProperties(assetPropertiesFile.get().getAsFile());
            var placeholders = new LinkedHashMap<String, String>();
            placeholders.put("{asset_index}", Objects.requireNonNull(assetProperties.assetIndex(), "asset_index"));
            placeholders.put("{assets_root}", Objects.requireNonNull(assetProperties.assetsRoot(), "assets_root"));
            placeholders.put("{natives}", run.getGameDirectory().get().dir("natives").getAsFile().getAbsolutePath());
            placeholders.put("{mcp_to_srg}", intermediateToNamedTsrg.get().getAsFile().getAbsolutePath());
            placeholders.put("{mcp_mappings}", mappingsCsv.get().getAsFile().getAbsolutePath());

            var environment = new LinkedHashMap<>(template.env());
            environment.replaceAll((key, value) -> {
                for (var placeholder : placeholders.entrySet()) {
                    value = value.replace(placeholder.getKey(), placeholder.getValue());
                }
                return value;
            });
            return environment;
        })));
    }

    /**
     * The legacy Forge splash screen crashes the client on macOS. Writes {@code config/splash.properties} with
     * {@code enabled=false} into the game directory when preparing client-like runs, preserving other properties.
     */
    private static void configureLegacyForgeSplashWorkaround(Project project, McpForgeExtension extension) {
        extension.getRuns().configureEach(run -> {
            // Capture only providers; the task action must not access the Project or the run model itself.
            var runType = run.getType();
            var gameDirectory = run.getGameDirectory();
            project.getTasks().named(InternalModelHelper.nameOfRun(run, "prepare", "run")).configure(task -> task.doLast(ignored -> {
                if (!isClientRunType(runType.get())) {
                    return;
                }

                var splashConfig = gameDirectory.get().getAsFile().toPath().resolve("config/splash.properties");
                try {
                    Files.createDirectories(splashConfig.getParent());

                    var properties = new Properties();
                    if (Files.isRegularFile(splashConfig)) {
                        try (var reader = Files.newBufferedReader(splashConfig, StandardCharsets.UTF_8)) {
                            properties.load(reader);
                        }
                    }
                    properties.setProperty("enabled", "false");

                    try (var writer = Files.newBufferedWriter(splashConfig, StandardCharsets.UTF_8)) {
                        properties.store(writer, "Splash screen properties");
                    }
                } catch (IOException e) {
                    throw new UncheckedIOException("Failed to disable the legacy Forge splash screen in " + splashConfig, e);
                }
            }));
        });
    }

    private static boolean isClientRunType(String runType) {
        return runType.equals("client") || runType.equals("data") || runType.equals("clientData");
    }

    private static PlatformSetup createPlatformSetup(
            DependencyFactory dependencyFactory,
            ResolvedMcpPlatform profile) {
        if (profile.artifacts() instanceof ResolvedMcpPlatform.LoaderArtifacts loaderArtifacts) {
            var loaderVersion = profile.loaderVersion();
            if (loaderVersion == null) {
                throw new IllegalStateException(profile.kind() + " is missing its loader version");
            }
            var loaderDependency = dependencyFactory.create(loaderArtifacts.platformDependencyNotation());
            if (profile.userdevProfile().usesCleanroomMetadata()) {
                CleanroomUserdevSupport.configureLoaderDependency(loaderDependency);
            }
            var dependencies = ModdingDependencies.create(
                    loaderDependency,
                    loaderArtifacts.userdevArtifactNotation(),
                    null,
                    null,
                    profile.versionCapabilities());
            var artifactNamingStrategy = ArtifactNamingStrategy.createNeoForge(
                    profile.versionCapabilities(), loaderArtifacts.artifactNamePrefix(), loaderVersion);
            return new PlatformSetup(dependencies, artifactNamingStrategy);
        }

        var vanillaArtifacts = (ResolvedMcpPlatform.VanillaArtifacts) profile.artifacts();
        var neoFormDependency = dependencyFactory.create(vanillaArtifacts.neoFormDependencyNotation());
        return new PlatformSetup(
                ModdingDependencies.createVanillaOnly(
                        neoFormDependency, vanillaArtifacts.neoFormArtifactNotation()),
                ArtifactNamingStrategy.createVanilla(profile.minecraftVersion()));
    }

    private record PlatformSetup(
            ModdingDependencies dependencies,
            ArtifactNamingStrategy artifactNamingStrategy) {}

    /**
     * Registers the platform metadata rules with bootstrapped config JSONs (see {@link MetadataBootstrap}).
     */
    private static void configureMetadataTransforms(Project project, ResolvedMcpPlatform profile) {
        switch (profile.kind()) {
            case NEOFORGE, FORGE -> {
                var loaderArtifacts = (ResolvedMcpPlatform.LoaderArtifacts) profile.artifacts();
                var platformNotation = loaderArtifacts.platformDependencyNotation();
                var forgeModule = platformNotation.substring(0, platformNotation.lastIndexOf(':'));
                var userdevConfigJson = MetadataBootstrap.readArtifactEntry(
                        project, loaderArtifacts.userdevArtifactNotation(), "config.json");
                project.getDependencies().getComponents().withModule(
                        forgeModule,
                        LegacyForgeMetadataTransform.class,
                        configuration -> configuration.params(profile.loaderVersion(), userdevConfigJson));
                registerMcpConfigTransform(project, profile.minecraftVersion());
            }
            case VANILLA_MCP -> registerMcpConfigTransform(project, profile.minecraftVersion());
            case CLEANROOM -> CleanroomUserdevSupport.configureMetadata(
                    project,
                    NativePlatform.current(),
                    (ResolvedMcpPlatform.LoaderArtifacts) profile.artifacts(),
                    profile.userdevProfile().specificationVersion());
        }
    }

    private static void registerMcpConfigTransform(Project project, String mcpConfigVersion) {
        var configJson = MetadataBootstrap.readArtifactEntry(
                project, "de.oceanlabs.mcp:mcp_config:" + mcpConfigVersion + "@zip", "config.json");
        project.getDependencies().getComponents().withModule(
                "de.oceanlabs.mcp:mcp_config",
                McpMetadataTransform.class,
                configuration -> configuration.params(mcpConfigVersion, configJson));
    }

    private static void configureRequiredRepositories(
            Project project,
            List<ResolvedMcpPlatform.RequiredRepository> requiredRepositories) {
        for (var requiredRepository : requiredRepositories) {
            switch (requiredRepository) {
                case MOJANG_LIBRARIES -> {
                    // LegacyRepositoriesPlugin already owns this repository.
                }
                case FORGE -> {
                    // LegacyRepositoriesPlugin owns the primary (POM-based) MinecraftForge repository.
                    // Legacy MCP-era modules on the Forge Maven are partially jar-only (no POM published), e.g.
                    // net.minecraftforge:legacydev pulled in through the Forge 1.12.2 userdev3 library list.
                    // Gradle's default metadata sources reject those, so add a scoped fallback that also accepts
                    // plain artifacts. It is only consulted when the primary repository finds no POM.
                    configureForgeArtifactMetadataRepository(project, requiredRepository);
                }
                case MAVEN_CENTRAL -> {
                    if (project.getRepositories().findByName(RepositoryHandler.DEFAULT_MAVEN_CENTRAL_REPO_NAME) == null) {
                        project.getRepositories().mavenCentral();
                    }
                }
                case CLEANROOM_RELEASES -> configureMavenRepository(
                        project, "Cleanroom Releases", requiredRepository, false);
                case CLEANROOM_SNAPSHOTS -> configureMavenRepository(
                        project, "Cleanroom Snapshots", requiredRepository, true);
                case ARCSEEKERS_RELEASES -> configureMavenRepository(
                        project, "Arcseekers Releases", requiredRepository, false);
                case APPLE_SILICON_LWJGL2 -> configureAppleSiliconLwjgl2Repository(project, requiredRepository);
                case JAVA_OBJECTIVE_C_BRIDGE -> configureJavaObjectiveCBridgeRepository(project, requiredRepository);
            }
        }
        if (requiredRepositories.contains(ResolvedMcpPlatform.RequiredRepository.CLEANROOM_RELEASES)
                || requiredRepositories.contains(ResolvedMcpPlatform.RequiredRepository.CLEANROOM_SNAPSHOTS)) {
            prioritizeMavenCentralBeforeMojang(project.getRepositories());
        }
    }

    private static void prioritizeMavenCentralBeforeMojang(RepositoryHandler repositories) {
        var central = repositories.findByName(RepositoryHandler.DEFAULT_MAVEN_CENTRAL_REPO_NAME);
        var mojang = repositories.findByName("Mojang Minecraft Libraries");
        if (central == null || mojang == null) {
            return;
        }
        var centralIndex = repositories.indexOf(central);
        var mojangIndex = repositories.indexOf(mojang);
        if (centralIndex < mojangIndex) {
            return;
        }
        repositories.remove(central);
        repositories.add(mojangIndex, central);
    }

    private static void configureForgeArtifactMetadataRepository(
            Project project,
            ResolvedMcpPlatform.RequiredRepository requiredRepository) {
        var name = "MinecraftForge (artifact metadata)";
        if (project.getRepositories().findByName(name) != null) {
            return;
        }
        project.getRepositories().maven(repository -> {
            repository.setName(name);
            repository.setUrl(URI.create(requiredRepository.url()));
            repository.metadataSources(sources -> {
                sources.mavenPom();
                sources.artifact();
            });
            // Scoped to the groups the toolchain resolves from the Forge Maven through Gradle; jar-only modules
            // exist in both (legacydev under net.minecraftforge, MCP data zips under de.oceanlabs.mcp).
            repository.content(content -> {
                content.includeGroup("net.minecraftforge");
                content.includeGroup("de.oceanlabs.mcp");
            });
        });
    }

    private static void configureMavenRepository(
            Project project,
            String name,
            ResolvedMcpPlatform.RequiredRepository requiredRepository,
            boolean snapshots) {
        if (project.getRepositories().findByName(name) != null) {
            return;
        }
        project.getRepositories().maven(repository -> {
            repository.setName(name);
            repository.setUrl(URI.create(requiredRepository.url()));
            repository.mavenContent(content -> {
                if (snapshots) {
                    content.snapshotsOnly();
                } else {
                    content.releasesOnly();
                }
            });
            repository.content(content -> {
                content.excludeGroup("curse.maven");
                switch (requiredRepository) {
                    case CLEANROOM_RELEASES, CLEANROOM_SNAPSHOTS -> {
                        content.includeGroup("com.cleanroommc");
                        content.includeGroup("top.outlands");
                    }
                    case ARCSEEKERS_RELEASES -> {
                        content.includeModule("com.cleanroommc", "lwjglx");
                        content.includeModule("com.cleanroommc", "sponge-mixin");
                        content.includeModule("de.oceanlabs.mcp", "mcp_config");
                    }
                    default -> throw new IllegalArgumentException(
                            "Unsupported filtered Maven repository " + requiredRepository);
                }
            });
        });
    }

    private static void configureAppleSiliconLwjgl2Repository(
            Project project,
            ResolvedMcpPlatform.RequiredRepository requiredRepository) {
        if (project.getRepositories().findByName("MinecraftMachina Apple Silicon LWJGL2") != null) {
            return;
        }
        var repositories = project.getRepositories();
        repositories.ivy(repository -> {
            repository.setName("MinecraftMachina Apple Silicon LWJGL2");
            repository.setUrl(URI.create(requiredRepository.url()));
            repository.patternLayout(layout -> layout.artifact("[module]-2.9.4-nightly-20150209-[classifier].[ext]"));
            repository.metadataSources(sources -> sources.artifact());
            repository.content(content -> {
                content.includeModule("org.lwjgl.lwjgl", "lwjgl");
                content.includeModule("org.lwjgl.lwjgl", "lwjgl-platform");
                content.includeModule("org.lwjgl.lwjgl", "lwjgl_util");
            });
        });
    }

    private static void configureJavaObjectiveCBridgeRepository(
            Project project,
            ResolvedMcpPlatform.RequiredRepository requiredRepository) {
        if (project.getRepositories().findByName("MinecraftMachina Java Objective-C Bridge") != null) {
            return;
        }
        project.getRepositories().ivy(repository -> {
            repository.setName("MinecraftMachina Java Objective-C Bridge");
            repository.setUrl(URI.create(requiredRepository.url()));
            repository.patternLayout(layout -> layout.artifact("[module]-1.1.[ext]"));
            repository.metadataSources(sources -> sources.artifact());
            repository.content(content -> content.includeModule("ca.weblite", "java-objc-bridge"));
        });
    }

    private static void validateProjectJavaToolchain(
            Project project,
            ResolvedMcpPlatform.JavaProfile javaProfile) {
        if (javaProfile.minimumProjectJavaVersion() == 0) {
            return;
        }
        var javaExtension = project.getExtensions().getByType(JavaPluginExtension.class);
        var languageVersion = javaExtension.getToolchain().getLanguageVersion();
        languageVersion.convention(JavaLanguageVersion.of(javaProfile.minimumProjectJavaVersion()));
        validateProjectJavaToolchain(languageVersion.get(), javaProfile.minimumProjectJavaVersion());
        project.afterEvaluate(ignored -> validateProjectJavaToolchain(languageVersion.get(), javaProfile.minimumProjectJavaVersion()));
    }

    private static void validateProjectJavaToolchain(
            JavaLanguageVersion languageVersion,
            int minimumProjectJavaVersion) {
        var projectJavaVersion = languageVersion.asInt();
        if (projectJavaVersion < minimumProjectJavaVersion) {
            throw new InvalidUserCodeException(
                    "This platform requires the project Java toolchain to use Java %d or newer, but it is configured for Java %d."
                            .formatted(minimumProjectJavaVersion, projectJavaVersion));
        }
    }

    private static void validateNeoFormRuntimeSupport(
            Project project,
            ResolvedMcpPlatform.NeoFormRuntimeRequirement requirement) {
        if (!(requirement instanceof ResolvedMcpPlatform.MinimumNeoFormRuntime minimum)) {
            return;
        }

        var neoFormRuntime = ExtensionUtils.getExtension(project, NeoFormRuntimeExtension.NAME, NeoFormRuntimeExtension.class);
        var nfrtVersion = neoFormRuntime.getVersion().get();
        if (isAtLeastVersion(nfrtVersion, minimum.minimumVersion())) {
            return;
        }

        throw new InvalidUserCodeException("""
                %s requires NeoFormRuntime %s or newer with %s. The selected NeoFormRuntime version is '%s'.
                Set the Gradle property 'neoForge.neoFormRuntime.version' or the neoFormRuntime.version extension property to a compatible NFRT build, such as '%s', until that support is available in the default NFRT release.""".formatted(
                minimum.platformName(),
                minimum.minimumVersion(),
                minimum.requiredCapability(),
                nfrtVersion,
                minimum.recommendedVersion()));
    }

    private static boolean isAtLeastVersion(String actual, String minimum) {
        var actualMatcher = NFRT_VERSION_PATTERN.matcher(actual);
        var minimumMatcher = NFRT_VERSION_PATTERN.matcher(minimum);
        if (!actualMatcher.find() || !minimumMatcher.find()) {
            return false;
        }
        for (var index = 1; index <= 3; index++) {
            var comparison = Integer.compare(
                    Integer.parseInt(actualMatcher.group(index)),
                    Integer.parseInt(minimumMatcher.group(index)));
            if (comparison != 0) {
                return comparison > 0;
            }
        }
        return true;
    }

    private void configureDependencyRemapping(Project project) {
        // JarJar cross-project deps must be remapped to SRG without affecting external deps (already in the right
        // namespace). Requesting the srg attribute on cross-project deps excludes the named variant from selection.
        var sourceSets = ExtensionUtils.getSourceSets(project);
        sourceSets.all(sourceSet -> {
            var configurationName = sourceSet.getTaskName(null, "jarJar");
            project.getConfigurations().getByName(configurationName).withDependencies(dependencies -> {
                dependencies.forEach(dep -> {
                    if (dep instanceof ProjectDependency projectDependency) {
                        projectDependency.attributes(a -> {
                            a.attribute(MinecraftMappings.ATTRIBUTE, srgMappings);
                        });
                    }
                });
            });
        });

        project.getDependencies().attributesSchema(schema -> {
            var attr = schema.attribute(MinecraftMappings.ATTRIBUTE);
            // Prefer named variants for cross-project deps where both named and obfuscated variants are available.
            attr.getDisambiguationRules().add(MappingsDisambiguationRule.class, config -> {
                config.params(namedMappings);
            });
        });
        // Give every jar the srg attribute so it can be force-remapped by requesting named.
        project.getDependencies().getArtifactTypes().named(ArtifactTypeDefinition.JAR_TYPE, type -> {
            type.getAttributes().attribute(MinecraftMappings.ATTRIBUTE, srgMappings);
        });

        // Keep potential mod artifacts in dedicated graphs. Platform and ordinary Java dependencies remain on the
        // standard classpaths and never request the named mapping attribute.
        for (var configurationName : MOD_DEPENDENCY_PARENT_CONFIGURATIONS) {
            createTransitiveModDependencyBucket(project, configurationName);
        }

        var configurations = project.getConfigurations();
        var compileClasspath = configurations.create(CONFIGURATION_COMPILE_MOD_CLASSPATH, c -> {
            c.setDescription("Named compile-time view of transitive MCP mod dependencies");
            c.setCanBeConsumed(false);
            c.setCanBeDeclared(false);
            c.setCanBeResolved(true);
            c.extendsFrom(
                    configurations.getByName("modImplementation"),
                    configurations.getByName("modCompileOnly"),
                    configurations.getByName("modApi"),
                    configurations.getByName("modCompileOnlyApi"));
            c.shouldResolveConsistentlyWith(configurations.getByName(JavaPlugin.COMPILE_CLASSPATH_CONFIGURATION_NAME));
            c.getAttributes().attribute(MinecraftMappings.ATTRIBUTE, namedMappings);
            c.getAttributes().attribute(
                    Usage.USAGE_ATTRIBUTE,
                    project.getObjects().named(Usage.class, Usage.JAVA_API));
        });
        var runtimeClasspath = configurations.create(CONFIGURATION_RUNTIME_MOD_CLASSPATH, c -> {
            c.setDescription("Named runtime view of transitive MCP mod dependencies");
            c.setCanBeConsumed(false);
            c.setCanBeDeclared(false);
            c.setCanBeResolved(true);
            c.extendsFrom(
                    configurations.getByName("modImplementation"),
                    configurations.getByName("modRuntimeOnly"),
                    configurations.getByName("modApi"));
            c.shouldResolveConsistentlyWith(configurations.getByName(JavaPlugin.RUNTIME_CLASSPATH_CONFIGURATION_NAME));
            c.getAttributes().attribute(MinecraftMappings.ATTRIBUTE, namedMappings);
            c.getAttributes().attribute(
                    Usage.USAGE_ATTRIBUTE,
                    project.getObjects().named(Usage.class, Usage.JAVA_RUNTIME));
        });

        attachModClasspathsToJavaModel(project, compileClasspath, runtimeClasspath);
        preservePublishedModDependencies(project);
    }

    /**
     * Creates a transitive {@code mod<Parent>} declaration bucket (e.g. {@code modImplementation}).
     */
    private static void createTransitiveModDependencyBucket(Project project, String parentName) {
        project.getConfigurations().create(
                "mod" + StringUtils.capitalize(parentName), spec -> {
                    spec.setDescription("Mod dependencies corresponding to " + parentName + " (transitive, selectively remapped SRG->named)");
                    spec.setCanBeConsumed(false);
                    spec.setCanBeResolved(false);
                    spec.setTransitive(true);
                });
    }

    private static void attachModClasspathsToJavaModel(
            Project project,
            Configuration compileModClasspath,
            Configuration runtimeModClasspath) {
        var sourceSets = ExtensionUtils.getSourceSets(project);
        for (var sourceSetName : List.of(SourceSet.MAIN_SOURCE_SET_NAME, SourceSet.TEST_SOURCE_SET_NAME)) {
            sourceSets.named(sourceSetName, sourceSet -> {
                sourceSet.setCompileClasspath(sourceSet.getCompileClasspath().plus(compileModClasspath));
                sourceSet.setRuntimeClasspath(sourceSet.getRuntimeClasspath().plus(runtimeModClasspath));
            });
        }
    }

    private static void preservePublishedModDependencies(Project project) {
        var configurations = project.getConfigurations();
        configurations.named(JavaPlugin.API_ELEMENTS_CONFIGURATION_NAME, c -> c.extendsFrom(
                configurations.getByName("modApi"),
                configurations.getByName("modCompileOnlyApi")));
        configurations.named(JavaPlugin.RUNTIME_ELEMENTS_CONFIGURATION_NAME, c -> c.extendsFrom(
                configurations.getByName("modImplementation"),
                configurations.getByName("modRuntimeOnly"),
                configurations.getByName("modApi")));
    }

    /**
     * Extracts Access Transformers declared via the {@code FMLAT} manifest attribute in dependency jars and feeds
     * them into the {@code accessTransformers} DataFileCollection so NFRT bakes them into the recompiled MC source.
     */
    private void configureDependencyAccessTransformers(Project project) {
        var atScan = project.getConfigurations().create("mcpAccessTransformerScan", c -> {
            c.setDescription("Mod dependencies scanned for FMLAT access transformers (raw SRG variant, no remapping)");
            c.setCanBeConsumed(false);
            c.setCanBeResolved(true);
            c.getAttributes().attribute(
                    MinecraftMappings.ATTRIBUTE,
                    project.getObjects().named(MinecraftMappings.class, MinecraftMappings.SRG));
        });
        for (var parentName : MOD_DEPENDENCY_PARENT_CONFIGURATIONS) {
            var name = "mod" + StringUtils.capitalize(parentName);
            var bucket = project.getConfigurations().findByName(name);
            if (bucket != null) {
                atScan.extendsFrom(bucket);
            }
        }

        var extractDepAts = project.getTasks().register(
                "extractDependencyAccessTransformers", ExtractDependencyAccessTransformers.class, task -> {
                    task.setGroup(Branding.MDG.internalTaskGroup());
                    task.setDescription("Extracts Access Transformers declared via FMLAT manifests in dependency jars (FG2/RFG parity).");
                    task.getOutputFile().set(project.getLayout().getBuildDirectory().file("moddev/dependencyATs.cfg"));
                    task.getDependencies().from(atScan);
                });

        var lfExt = project.getExtensions().getByType(McpForgeExtension.class);
        lfExt.getAccessTransformers().from(extractDepAts.flatMap(ExtractDependencyAccessTransformers::getOutputFile));
        project.getTasks().withType(CreateMinecraftArtifacts.class).configureEach(t -> t.dependsOn(extractDepAts));
    }

    /**
     * Creates the raw runtime-mod view used to discover dependency {@code FMLCorePlugin} manifests.
     */
    private Configuration configureDependencyCoremodScanning(Project project) {
        var coremodScan = project.getConfigurations().create("mcpCoremodScan", c -> {
            c.setDescription("Runtime mod dependencies scanned for FMLCorePlugin manifests (raw SRG variant, no remapping)");
            c.setCanBeConsumed(false);
            c.setCanBeResolved(true);
            c.getAttributes().attribute(
                    MinecraftMappings.ATTRIBUTE,
                    project.getObjects().named(MinecraftMappings.class, MinecraftMappings.SRG));
        });
        for (var parentName : RUNTIME_MOD_DEPENDENCY_PARENT_CONFIGURATIONS) {
            coremodScan.extendsFrom(project.getConfigurations().getByName("mod" + StringUtils.capitalize(parentName)));
        }
        return coremodScan;
    }

    /**
     * Filters the named runtime-mod view to artifacts that a platform should discover as mods.
     */
    private FileCollection discoverableRuntimeMods(Project project) {
        return project.getConfigurations()
                .getByName(CONFIGURATION_RUNTIME_MOD_CLASSPATH)
                .filter(McpDependencyArtifactInspector::isDiscoverableMod);
    }

    private Provider<String> createAutomaticCoremods(Project project, ResolvedMcpPlatform profile) {
        var projectCoremod = project.getObjects().property(String.class).convention("");
        var discovery = profile.behavior().dependencyCoremods();
        if (!discovery.enabled()) {
            return projectCoremod;
        }

        var initialProjectCoremod = resolveCoreModClassProperty(project);
        if (initialProjectCoremod != null) {
            projectCoremod.set(initialProjectCoremod);
        }
        project.afterEvaluate(ignored -> {
            var configuredProjectCoremod = resolveCoreModClassProperty(project);
            projectCoremod.set(configuredProjectCoremod == null ? "" : configuredProjectCoremod);
        });

        if (discovery == ResolvedMcpPlatform.DependencyCoremodDiscovery.PLATFORM_NATIVE) {
            return projectCoremod;
        }

        return configureDependencyCoremodScanning(project)
                .getElements()
                .zip(projectCoremod, (elements, configuredProjectCoremod) -> {
                    var files = new LinkedHashSet<File>();
                    elements.forEach(element -> files.add(element.getAsFile()));
                    var coremods = scanManifests(files);
                    addCoremodClasses(coremods, configuredProjectCoremod);
                    return String.join(",", coremods);
                });
    }

    private void configureRunTasks(Project project, ResolvedMcpPlatform profile) {
        var compatibility = profile.compatibility();
        project.getTasks().withType(RunGameTask.class).configureEach(task -> {
            if (!compatibility.forgeGradle2CacheEnabled()) {
                return;
            }

            // FG2 cache properties depend on files produced by createMinecraftArtifacts, so set them at execution.
            task.doFirst(t -> {
                var cacheTask = (PopulateForgeGradleMcpCache) project.getTasks().getByName("populateForgeGradleMcpCache");
                var cacheBase = cacheTask.getCacheBaseDirectory().get();
                var srgsDir = Path.of(cacheBase, cacheTask.getMinecraftVersion().get(), "srgs");
                if (Files.isDirectory(srgsDir)) {
                    // Mirror FG-2's GradleStartCommon: expose every SRG map it would have generated plus the
                    // CSV dir, so 1.12.2 mods (e.g. CodeChickenLib) that read these at runtime resolve correctly.
                    task.systemProperty("net.minecraftforge.gradle.GradleStart.srgDir", srgsDir.toString());
                    task.systemProperty("net.minecraftforge.gradle.GradleStart.csvDir", cacheBase);
                    putSrgProperty(task, srgsDir, "notch-srg", "net.minecraftforge.gradle.GradleStart.srg.notch-srg");
                    putSrgProperty(task, srgsDir, "notch-mcp", "net.minecraftforge.gradle.GradleStart.srg.notch-mcp");
                    putSrgProperty(task, srgsDir, "srg-mcp", "net.minecraftforge.gradle.GradleStart.srg.srg-mcp");
                    putSrgProperty(task, srgsDir, "mcp-srg", "net.minecraftforge.gradle.GradleStart.srg.mcp-srg");
                    putSrgProperty(task, srgsDir, "mcp-notch", "net.minecraftforge.gradle.GradleStart.srg.mcp-notch");
                }
            });
        });
    }

    private static void putSrgProperty(RunGameTask task, Path srgsDir, String fileName, String key) {
        var file = srgsDir.resolve(fileName + ".srg");
        if (Files.exists(file)) {
            task.systemProperty(key, file.toString());
        }
    }

    private static @Nullable String resolveCoreModClassProperty(Project project) {
        var coreModPluginPath = project.findProperty("coreModPluginPath");
        if (coreModPluginPath != null) {
            var path = coreModPluginPath.toString().trim();
            if (!path.isEmpty()) {
                return path;
            }
        }
        var coreModClass = project.findProperty("coreModClass");
        if (coreModClass == null) {
            return null;
        }
        var value = coreModClass.toString().trim();
        if (value.isEmpty()) {
            return null;
        }
        var modGroup = project.findProperty("modGroup");
        var prefix = modGroup != null && !modGroup.toString().isBlank()
                ? modGroup.toString().trim()
                : project.getGroup().toString();
        if (prefix.isEmpty()) {
            project.getLogger().warn(
                    "coreModClass '{}' declared but neither 'modGroup' nor a project group is set; using as-is",
                    value);
            return value;
        }
        return prefix + "." + value;
    }

    private static Set<String> scanManifests(Set<File> files) {
        var coremodClasses = new TreeSet<String>();
        var seen = new HashSet<Path>();
        for (var file : files) {
            if (!seen.add(file.toPath())) {
                continue;
            }
            var manifest = readManifest(file);
            if (manifest == null) {
                continue;
            }
            var corePlugin = manifest.getMainAttributes().getValue("FMLCorePlugin");
            if (corePlugin != null && !corePlugin.isBlank()) {
                coremodClasses.add(corePlugin.trim());
            }
        }
        return coremodClasses;
    }

    private static void addCoremodClasses(Set<String> target, String classes) {
        if (classes == null || classes.isBlank()) {
            return;
        }
        for (var coremodClass : classes.split(",")) {
            if (!coremodClass.isBlank()) {
                target.add(coremodClass.trim());
            }
        }
    }

    private static Manifest readManifest(File file) {
        try {
            if (file.isDirectory()) {
                var mf = file.toPath().resolve("META-INF").resolve("MANIFEST.MF");
                if (!Files.exists(mf)) {
                    return null;
                }
                try (var in = Files.newInputStream(mf)) {
                    return new Manifest(in);
                }
            } else if (file.getName().endsWith(".jar")) {
                try (var jar = new JarFile(file)) {
                    return jar.getManifest();
                }
            }
        } catch (IOException ignored) {}
        return null;
    }

    static class McpHooks implements McpToolchainHooks {
        private static final String COREMOD_PROPERTY = "fml.coreMods.load";

        private final ResolvedMcpPlatform.NativeProfile nativeProfile;
        private final ResolvedMcpPlatform.PlatformBehavior behavior;
        private final Provider<String> automaticCoremods;
        private final FileCollection runtimeModClasspath;
        private final ConfigurableFileCollection mixinEarlyRunClasspath;
        private final @Nullable String extractedNativesDependency;

        McpHooks(
                ResolvedMcpPlatform profile,
                Provider<String> automaticCoremods,
                FileCollection runtimeModClasspath,
                ConfigurableFileCollection mixinEarlyRunClasspath) {
            nativeProfile = profile.nativeProfile();
            behavior = profile.behavior();
            this.automaticCoremods = automaticCoremods;
            this.runtimeModClasspath = runtimeModClasspath;
            this.mixinEarlyRunClasspath = mixinEarlyRunClasspath;
            extractedNativesDependency = profile.nativeProfile() == ResolvedMcpPlatform.NativeProfile.RUNTIME_CLASSPATH_WITH_EXTRACTION
                    ? ((ResolvedMcpPlatform.LoaderArtifacts) profile.artifacts()).platformDependencyNotation()
                    : null;
        }

        @Override
        public void configureRuntimeNatives(Configuration configuration, DependencyFactory dependencyFactory, String minecraftVersion) {
            if (nativeProfile.configuresLegacyLwjgl2Natives()) {
                Lwjgl2Natives.configureRuntime(configuration, dependencyFactory, minecraftVersion);
            }
        }

        @Override
        public void configureNativeLibraries(Configuration nativeLibraries, DependencyFactory dependencyFactory, String minecraftVersion) {
            if (nativeProfile.configuresLegacyLwjgl2Natives()) {
                Lwjgl2Natives.configure(nativeLibraries, dependencyFactory, minecraftVersion);
            }
            if (extractedNativesDependency != null) {
                nativeLibraries.getDependencies().add(dependencyFactory.create(extractedNativesDependency)
                        .capabilities(caps -> caps.requireCapability(
                                CleanroomMetadataTransform.CAPABILITY_GROUP + ":" + CleanroomMetadataTransform.NATIVES_CAPABILITY)));
            }
        }

        @Override
        public boolean usesNativeExtraction(String minecraftVersion) {
            return nativeProfile.usesNativeExtraction();
        }

        @Override
        public boolean requiresExplicitNativeLibraryPath(String minecraftVersion) {
            return extractedNativesDependency != null;
        }

        @Override
        public boolean usesVanillaNativeLibraries(String minecraftVersion) {
            return nativeProfile.usesVanillaNativeLibraries();
        }

        @Override
        public boolean usesLegacyAppleLwjgl2(String minecraftVersion) {
            return nativeProfile.configuresLegacyLwjgl2Natives()
                    && Lwjgl2Natives.shouldUseAppleNativeReplacement(
                            minecraftVersion, System.getProperty("os.name"), System.getProperty("os.arch"));
        }

        @Override
        public Provider<Map<String, String>> prepareRunSystemProperties(
                Provider<Map<String, String>> systemProperties) {
            if (!behavior.dependencyCoremods().enabled()) {
                return systemProperties;
            }
            return automaticCoremods.zip(systemProperties, (discovered, configured) -> {
                var result = new LinkedHashMap<>(configured);
                var coremods = new LinkedHashSet<String>();
                addCoremodClasses(coremods, discovered);
                addCoremodClasses(coremods, configured.get(COREMOD_PROPERTY));
                if (coremods.isEmpty()) {
                    result.remove(COREMOD_PROPERTY);
                } else {
                    result.put(COREMOD_PROPERTY, String.join(",", coremods));
                }
                return result;
            });
        }

        @Override
        public void configureAdditionalRunDiscoveryPaths(ConfigurableFileCollection discoveryPaths) {
            if (behavior.runDiscovery().runtimeModsOnDiscoveryPath()) {
                discoveryPaths.from(runtimeModClasspath);
            }
        }

        @Override
        public void configureAdditionalRunClasspathPaths(ConfigurableFileCollection classpathPaths) {
            if (behavior.runDiscovery().mixinResourcesOnLaunchClasspath()) {
                classpathPaths.from(mixinEarlyRunClasspath);
            }
        }
    }
}
