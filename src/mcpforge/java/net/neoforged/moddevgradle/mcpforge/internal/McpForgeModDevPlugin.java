package net.neoforged.moddevgradle.mcpforge.internal;

import javax.inject.Inject;
import net.neoforged.minecraftdependencies.MinecraftDependenciesPlugin;
import net.neoforged.moddevgradle.internal.Branding;
import net.neoforged.moddevgradle.internal.DataFileCollections;
import net.neoforged.moddevgradle.internal.ModDevArtifactsWorkflow;
import net.neoforged.moddevgradle.internal.ModDevRunWorkflow;
import net.neoforged.moddevgradle.internal.RunExecutionProfile;
import net.neoforged.moddevgradle.internal.jarjar.JarJarPlugin;
import net.neoforged.moddevgradle.internal.utils.ExtensionUtils;
import net.neoforged.moddevgradle.internal.utils.OperatingSystem;
import net.neoforged.moddevgradle.legacyforge.dsl.ObfuscationExtension;
import net.neoforged.moddevgradle.legacyforge.internal.LegacyRepositoriesPlugin;
import net.neoforged.moddevgradle.legacyforge.internal.NonStrictDependencyTransform;
import net.neoforged.moddevgradle.mcpforge.dsl.McpForgeExtension;
import net.neoforged.moddevgradle.mcpforge.dsl.McpForgeMixinExtension;
import net.neoforged.moddevgradle.mcpforge.dsl.McpForgeModdingSettings;
import net.neoforged.nfrtgradle.NeoFormRuntimePlugin;
import org.gradle.api.InvalidUserCodeException;
import org.gradle.api.Plugin;
import org.gradle.api.Project;
import org.gradle.api.file.FileCollection;
import org.gradle.api.model.ObjectFactory;
import org.gradle.api.plugins.JavaLibraryPlugin;
import org.gradle.api.plugins.JavaPlugin;
import org.gradle.api.tasks.SourceSet;
import org.gradle.api.tasks.SourceSetContainer;
import org.gradle.jvm.tasks.Jar;
import org.jetbrains.annotations.ApiStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The MCP-based Forge toolchain for 1.12.2 and other legacy versions (plugin id {@code net.neoforged.moddev.mcpforge}).
 */
@ApiStatus.Internal
public class McpForgeModDevPlugin implements Plugin<Project> {
    private static final Logger LOG = LoggerFactory.getLogger(McpForgeModDevPlugin.class);

    public static final String MIXIN_EXTENSION = "mixin";
    public static final String OBFUSCATION_EXTENSION = "obfuscation";
    public static final String MCPFORGE_EXTENSION = "mcpForge";

    public static final String CONFIGURATION_TOOL_ART = "autoRenamingToolRuntime";
    public static final String CONFIGURATION_TOOL_INSTALLERTOOLS = "installerToolsRuntime";

    private final ModDependencyClasspaths modDependencyClasspaths;

    @Inject
    public McpForgeModDevPlugin(ObjectFactory objectFactory) {
        modDependencyClasspaths = new ModDependencyClasspaths(objectFactory);
    }

    @Override
    public void apply(Project project) {
        assertNoOtherForgeModdingPlugin(project);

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
        // The forge/mcp_config metadata rules are registered per-version at enable time (see PlatformMetadataRules).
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
        var mixin = project.getExtensions().create(MIXIN_EXTENSION, McpForgeMixinExtension.class, project, obf.getNamedToSrgMappings(), extraMixinMappings);
        // Defaults matching MixinGradle.
        mixin.getDefaultObfuscationEnv().convention("searge");
        mixin.getQuiet().convention(false);
        mixin.getShowMessageTypes().convention(false);
        mixin.getDisableTargetValidator().convention(false);
        mixin.getDisableTargetExport().convention(false);
        mixin.getDisableOverwriteChecker().convention(false);

        modDependencyClasspaths.create(project);

        var dataFileCollections = DataFileCollections.create(project);
        var extension = project.getExtensions().create(
                MCPFORGE_EXTENSION,
                McpForgeExtension.class,
                project,
                dataFileCollections.accessTransformers().extension(),
                dataFileCollections.interfaceInjectionData().extension());
        // Collect Access Transformers declared by dependency jars via their FMLAT manifest (FG2/RFG parity).
        DependencyAccessTransformers.configure(project, extension);
    }

    public void enable(Project project, McpForgeModdingSettings settings, McpForgeExtension extension) {
        var profile = new McpPlatformResolver().resolve(new McpPlatformRequest(
                settings.getNeoForgeVersion(),
                settings.getForgeVersion(),
                settings.getCleanroomVersion(),
                settings.getMcpVersion(),
                settings.getMcpMappings()));
        var versionCapabilities = profile.versionCapabilities();
        PlatformRequirements.enforce(project, profile);
        // Registering the metadata rules resolves the userdev/installer/mcp_config archives, so they can only be read
        // through repositories that already exist: the McpForgeRepositories parameter is what orders the two steps.
        var repositories = McpForgeRepositories.declare(project, profile.requiredRepositories());
        PlatformMetadataRules.register(project, profile, repositories);

        var discoveredCoremods = Coremods.discover(project, profile);
        FileCollection runtimeModClasspath = profile.runtimeModsOnDiscoveryPath()
                ? ModDependencyClasspaths.discoverableRuntimeMods(project)
                : project.files();
        var mixin = ExtensionUtils.getExtension(project, MIXIN_EXTENSION, McpForgeMixinExtension.class);
        // A convention rather than a value, so a build that sets the toggle itself keeps winning no matter whether it
        // does so before or after enable() runs.
        mixin.getWriteConfigsToJarManifest().convention(profile.mixin().configsInJarManifestByDefault());

        var platformDependencies = PlatformDependencies.create(project.getDependencyFactory(), profile);
        var dependencies = platformDependencies.dependencies();
        var configurations = project.getConfigurations();
        var artifacts = ModDevArtifactsWorkflow.create(
                project,
                settings.getEnabledSourceSets(),
                Branding.MDG,
                extension,
                dependencies,
                platformDependencies.artifactNamingStrategy(),
                configurations.getByName(DataFileCollections.CONFIGURATION_ACCESS_TRANSFORMERS),
                configurations.getByName(DataFileCollections.CONFIGURATION_INTERFACE_INJECTION_DATA),
                versionCapabilities,
                false, // disableRecompilation is not supported by mcpforge (no-recompile/binary-patch path is not viable for 1.12.2/MCP)
                profile.mcpMappings(),
                Math.max(versionCapabilities.javaVersion(), profile.javaProfile().minimumProjectJavaVersion()),
                profile.javaProfile().javaVersion(),
                profile.javaProfile().javaVersion(),
                repositories.neoFormRuntimeUrls());

        // Configure the mixin and obfuscation extensions.
        var obf = ExtensionUtils.getExtension(project, OBFUSCATION_EXTENSION, ObfuscationExtension.class);
        var mappings = McpMappingArtifacts.request(artifacts);
        obf.getNamedToSrgMappings().set(mappings.namedToIntermediate());
        obf.getSrgToNamedMappings().set(mappings.mappingsCsv());
        if (profile.userdevProfile().suppliesRunEnvironment()) {
            UserDevRunEnvironment.configure(
                    project,
                    extension,
                    dependencies,
                    mappings.intermediateToNamedTsrgPath(),
                    mappings.mappingsCsvPath());
        }
        if (profile.compatibility().forgeGradle2CacheEnabled()) {
            ForgeGradleMcpCache.configure(project, profile, extension, mappings);
        }

        ModDevRunWorkflow.create(
                project,
                Branding.MDG,
                artifacts,
                extension.getRuns(),
                new RunExecutionProfile(
                        profile.runtimeClasspath(), profile.javaProfile().javaVersion()));

        RunNativeLibraries.configure(project, profile, extension);
        // The 1.12.2 Forge splash screen crashes the client on macOS; disable it when preparing client-like runs.
        // This runs after ModDevRunWorkflow.create so the prepare tasks exist for runs registered before enable().
        if (profile.compatibility().legacyForgeSplashWorkaroundEnabled()
                && OperatingSystem.current() == OperatingSystem.MACOS) {
            LegacyForgeSplashScreen.disableForClientRuns(project, extension);
        }
        PlatformRuns.configure(
                project,
                profile,
                extension,
                mixin,
                mappings,
                runtimeModClasspath,
                discoveredCoremods,
                settings.getEnabledSourceSets());

        if (settings.isObfuscateJar()) {
            var reobfJar = obf.reobfuscate(
                    project.getTasks().named(JavaPlugin.JAR_TASK_NAME, Jar.class),
                    project.getExtensions().getByType(SourceSetContainer.class).getByName(SourceSet.MAIN_SOURCE_SET_NAME));

            project.getTasks().named("assemble", assemble -> assemble.dependsOn(reobfJar));
        }

        // Forge expects the mapping csv files on the root classpath.
        artifacts.runtimeDependencies()
                .getDependencies().add(project.getDependencyFactory().create(project.files(mappings.mappingsCsv())));

        modDependencyClasspaths.registerRemappingTransform(project, obf, extension);
    }

    /**
     * The MCP and legacy Forge toolchains both own the {@code mixin} and {@code obfuscation} extensions, so a project
     * can only have one of them. Whichever is applied second would otherwise fail on the extension name alone, without
     * saying which two plugins are in each other's way.
     */
    private static void assertNoOtherForgeModdingPlugin(Project project) {
        if (project.getExtensions().findByName(OBFUSCATION_EXTENSION) != null) {
            throw new InvalidUserCodeException(
                    "Another Forge modding plugin has already been applied to " + project.getPath()
                            + ", and the 'mixin' and 'obfuscation' extensions can only belong to one of them. Apply"
                            + " net.neoforged.moddev.mcpforge for Minecraft 1.12.2 and net.neoforged.moddev.legacyforge"
                            + " for 1.17 through 1.20.1, one per project.");
        }
    }
}
