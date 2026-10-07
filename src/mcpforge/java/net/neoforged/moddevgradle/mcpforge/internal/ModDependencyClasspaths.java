package net.neoforged.moddevgradle.mcpforge.internal;

import java.io.File;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import net.neoforged.moddevgradle.internal.utils.ExtensionUtils;
import net.neoforged.moddevgradle.internal.utils.StringUtils;
import net.neoforged.moddevgradle.legacyforge.dsl.ObfuscationExtension;
import net.neoforged.moddevgradle.legacyforge.internal.MappingsDisambiguationRule;
import net.neoforged.moddevgradle.legacyforge.internal.MinecraftMappings;
import net.neoforged.moddevgradle.mcpforge.dsl.McpForgeExtension;
import org.gradle.api.Project;
import org.gradle.api.artifacts.Configuration;
import org.gradle.api.artifacts.ProjectDependency;
import org.gradle.api.artifacts.type.ArtifactTypeDefinition;
import org.gradle.api.attributes.Usage;
import org.gradle.api.file.FileCollection;
import org.gradle.api.model.ObjectFactory;
import org.gradle.api.plugins.JavaPlugin;
import org.gradle.api.tasks.SourceSet;

/**
 * The classpaths built from the mod dependencies a build declares in the {@code mod*} buckets: a named compile-time and
 * a named runtime view, and the SRG-to-named remapping that fills them. Only mod dependencies may be remapped, which is
 * why they get their own buckets.
 */
final class ModDependencyClasspaths {
    static final String CONFIGURATION_COMPILE_MOD_CLASSPATH = "mcpCompileModClasspath";
    static final String CONFIGURATION_RUNTIME_MOD_CLASSPATH = "mcpRuntimeModClasspath";
    /** The Java configurations that get a {@code mod*} counterpart. */
    static final List<String> PARENT_CONFIGURATIONS = List.of(
            JavaPlugin.IMPLEMENTATION_CONFIGURATION_NAME,
            JavaPlugin.RUNTIME_ONLY_CONFIGURATION_NAME,
            JavaPlugin.COMPILE_ONLY_CONFIGURATION_NAME,
            JavaPlugin.API_CONFIGURATION_NAME,
            JavaPlugin.COMPILE_ONLY_API_CONFIGURATION_NAME);

    private final MinecraftMappings namedMappings;
    private final MinecraftMappings srgMappings;

    ModDependencyClasspaths(ObjectFactory objectFactory) {
        namedMappings = objectFactory.named(MinecraftMappings.class, MinecraftMappings.NAMED);
        srgMappings = objectFactory.named(MinecraftMappings.class, MinecraftMappings.SRG);
    }

    /** Name of the {@code mod*} bucket that corresponds to a Java configuration. */
    static String bucketName(String parentConfiguration) {
        return "mod" + StringUtils.capitalize(parentConfiguration);
    }

    void create(Project project) {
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
        for (var configurationName : PARENT_CONFIGURATIONS) {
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
     * Registers the transform that produces the named artifacts the named classpath views resolve to, together with
     * the {@code mixinProvider} exemption list it needs.
     */
    void registerRemappingTransform(Project project, ObfuscationExtension obf, McpForgeExtension extension) {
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
        mixinProviderConfig.withDependencies(deps -> extension.getMixinProviders().get()
                .forEach(notation -> deps.add(project.getDependencyFactory().create(notation))));

        // The RemappingTransform strips bundled org.spongepowered.asm.* from non-provider jars (post-remap) so an old
        // bundled Mixin can't shadow the declared provider.
        project.getDependencies().registerTransform(RemappingTransform.class, params -> {
            params.parameters(parameters -> {
                obf.configureSrgToNamedOperation(parameters.getRemapOperation());
                parameters.getMixinProviderFileNames().set(mixinProviderConfig.getElements().map(elements -> {
                    var names = new LinkedHashSet<String>();
                    elements.forEach(element -> names.add(element.getAsFile().getName()));
                    return names;
                }));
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
     * The runtime mod dependencies a platform has to hand to its own mod discovery, classified once per artifact. Kept
     * as a filtered file collection because that is what the configuration cache can resolve while it stores an entry.
     */
    static FileCollection discoverableRuntimeMods(Project project) {
        var runtimeModClasspath = project.getConfigurations().getByName(CONFIGURATION_RUNTIME_MOD_CLASSPATH);
        var classifications = new ConcurrentHashMap<ArtifactState, Boolean>();
        return runtimeModClasspath.filter(
                file -> classifications.computeIfAbsent(ArtifactState.of(file), state -> classify(file)));
    }

    /** Whether an artifact is a mod; not-yet-produced files count as mods. */
    private static boolean classify(File file) {
        return !file.exists() || ModDiscovery.finds(file);
    }

    /** What the classification of an artifact was made from, so that a rebuilt artifact is classified again. */
    private record ArtifactState(String path, long length, long lastModified) {
        static ArtifactState of(File file) {
            return new ArtifactState(file.getAbsolutePath(), file.length(), file.lastModified());
        }
    }

    /**
     * Creates a transitive {@code mod<Parent>} declaration bucket (e.g. {@code modImplementation}).
     */
    private static void createTransitiveModDependencyBucket(Project project, String parentName) {
        project.getConfigurations().create(
                bucketName(parentName), spec -> {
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
}
