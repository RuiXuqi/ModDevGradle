package net.neoforged.moddevgradle.mcpforge.dsl;

import java.util.IdentityHashMap;
import java.util.Map;
import javax.inject.Inject;
import net.neoforged.moddevgradle.mcpforge.internal.McpForgeMixinCompilerArgs;
import org.gradle.api.Project;
import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.file.RegularFile;
import org.gradle.api.provider.ListProperty;
import org.gradle.api.provider.MapProperty;
import org.gradle.api.provider.Property;
import org.gradle.api.provider.Provider;
import org.gradle.api.tasks.SourceSet;
import org.gradle.api.tasks.Sync;
import org.gradle.api.tasks.TaskProvider;
import org.gradle.api.tasks.compile.JavaCompile;
import org.gradle.jvm.tasks.Jar;
import org.jetbrains.annotations.ApiStatus;

/**
 * The {@code mixin} extension of the mcpforge plugin: it configures the MCP-era (SRG) Mixin annotation processor,
 * routes the declared mixin configs to the jar manifest and to the launch classpath of a run, and the generated refmap
 * to the jar.
 */
public abstract class McpForgeMixinExtension {
    private final Project project;
    private final Provider<RegularFile> officialToSrg;
    private final ConfigurableFileCollection extraMappingFiles;
    private final ConfigurableFileCollection earlyRunClasspath;
    private final Map<SourceSet, TaskProvider<Sync>> earlyRunResourceTasks = new IdentityHashMap<>();

    @Inject
    public McpForgeMixinExtension(Project project,
            Provider<RegularFile> officialToSrg,
            ConfigurableFileCollection extraMappingFiles) {
        this.project = project;
        this.officialToSrg = officialToSrg;
        this.extraMappingFiles = extraMappingFiles;
        this.earlyRunClasspath = project.files();
        configureMixinManifestAttribute();
    }

    public abstract Property<String> getDefaultObfuscationEnv();

    public abstract Property<Boolean> getQuiet();

    public abstract Property<Boolean> getShowMessageTypes();

    public abstract Property<Boolean> getDisableTargetValidator();

    public abstract Property<Boolean> getDisableTargetExport();

    public abstract Property<Boolean> getDisableOverwriteChecker();

    public abstract Property<String> getOverwriteErrorLevel();

    public abstract ConfigurableFileCollection getExtraMappings();

    public abstract MapProperty<String, String> getTokens();

    public abstract MapProperty<String, String> getMessages();

    public abstract ListProperty<String> getConfigs();

    /**
     * Whether the declared configs are written to the {@code MixinConfigs} jar manifest attribute. Only the Cleanroom
     * loader reads that attribute, so the plugin turns this on for Cleanroom and leaves it off for Forge and for the
     * vanilla MCP platform, which take the configs as {@code --mixin.config} program arguments instead. Setting it
     * explicitly overrides that default, whether that happens before or after modding is enabled.
     */
    public abstract Property<Boolean> getWriteConfigsToJarManifest();

    public void config(String name) {
        earlyRunResourceTasks.computeIfAbsent(getMainSourceSet(), this::createEarlyRunResourcesTask);
        getConfigs().add(name);
    }

    public void extraMapping(Object file) {
        getExtraMappings().from(file);
    }

    public void token(String name) {
        getTokens().put(name, "true");
    }

    public void token(String name, String value) {
        getTokens().put(name, value);
    }

    public void tokens(Map<String, String> map) {
        getTokens().putAll(map);
    }

    public void quiet() {
        getQuiet().set(true);
    }

    public void showMessageTypes() {
        getShowMessageTypes().set(true);
    }

    public void disableTargetValidator() {
        getDisableTargetValidator().set(true);
    }

    public void disableTargetExport() {
        getDisableTargetExport().set(true);
    }

    public void disableOverwriteChecker() {
        getDisableOverwriteChecker().set(true);
    }

    public void overwriteErrorLevel(String level) {
        getOverwriteErrorLevel().set(level);
    }

    public void messages(Map<String, String> map) {
        getMessages().putAll(map);
    }

    public Provider<RegularFile> add(String refmap) {
        return add(getMainSourceSet(), refmap);
    }

    public Provider<RegularFile> add(String sourceSetName, String refmap) {
        return add(project.getExtensions().getByType(org.gradle.api.plugins.JavaPluginExtension.class)
                .getSourceSets().getByName(sourceSetName), refmap);
    }

    public Provider<RegularFile> add(SourceSet sourceSet, String refmap) {
        var mappingFile = project.getLayout().getBuildDirectory().dir("mixin")
                .map(d -> d.file(refmap + ".mappings.srg"));
        var refMapFile = project.getLayout().getBuildDirectory().dir("mixin")
                .map(d -> d.file(refmap));

        project.getTasks().named(sourceSet.getCompileJavaTaskName(), JavaCompile.class).configure(compile -> {
            var compilerArgs = project.getObjects().newInstance(McpForgeMixinCompilerArgs.class);
            compilerArgs.getRefmap().set(refMapFile);
            compilerArgs.getOutMappings().set(mappingFile);
            compilerArgs.getInMappings().set(officialToSrg);
            compilerArgs.getExtraMappings().from(getExtraMappings());
            compilerArgs.getDefaultObfuscationEnv().set(getDefaultObfuscationEnv());
            compilerArgs.getQuiet().set(getQuiet());
            compilerArgs.getShowMessageTypes().set(getShowMessageTypes());
            compilerArgs.getDisableTargetValidator().set(getDisableTargetValidator());
            compilerArgs.getDisableTargetExport().set(getDisableTargetExport());
            compilerArgs.getDisableOverwriteChecker().set(getDisableOverwriteChecker());
            compilerArgs.getOverwriteErrorLevel().set(getOverwriteErrorLevel());
            compilerArgs.getTokens().set(getTokens());
            compilerArgs.getMessages().set(getMessages());
            compile.getOptions().getCompilerArgumentProviders().add(compilerArgs);
        });

        extraMappingFiles.from(mappingFile);

        // The refmap holds SRG names, so it only belongs in the jar: on a development classpath it makes Mixin look for
        // SRG names the loaded MCP-named classes do not have, and an @Accessor target stays unrewritten by the run's
        // mixin.env.refMapRemappingFile and dies as InvalidAccessorException.
        // We use matching because there's no guarantee each sourceset will have a jar task
        project.getTasks().withType(Jar.class).matching(jar -> jar.getName().equals(sourceSet.getJarTaskName())).configureEach(jar -> {
            jar.from(refMapFile);
        });

        // A source set carrying mixins is one whose configs a run may have to see before the mod jar is built.
        earlyRunResourceTasks.computeIfAbsent(sourceSet, this::createEarlyRunResourcesTask);

        return refMapFile;
    }

    /**
     * The directories holding the mixin configs a run has to see before the mod jar is built. The refmap is
     * deliberately not among them; see {@link #add(SourceSet, String)}.
     */
    @ApiStatus.Internal
    public ConfigurableFileCollection getEarlyRunClasspath() {
        earlyRunResourceTasks.computeIfAbsent(getMainSourceSet(), this::createEarlyRunResourcesTask);
        return earlyRunClasspath;
    }

    private TaskProvider<Sync> createEarlyRunResourcesTask(SourceSet sourceSet) {
        var outputDirectory = project.getLayout().getBuildDirectory().dir("mixin/run/" + sourceSet.getName());
        var task = project.getTasks().register(
                sourceSet.getTaskName("prepare", "MixinRunResources"),
                Sync.class,
                sync -> {
                    sync.into(outputDirectory);
                    sync.from(getConfigs().map(configs -> configs.isEmpty()
                            ? project.files()
                            : sourceSet.getResources().matching(patterns -> patterns.include(configs))));
                });
        earlyRunClasspath
                .from(getConfigs().map(configs -> configs.isEmpty()
                        ? project.files()
                        : project.files(outputDirectory)))
                .builtBy(task);
        return task;
    }

    /**
     * Wires the {@code MixinConfigs} jar manifest attribute, which only the Cleanroom loader reads, to
     * {@link #getWriteConfigsToJarManifest()} and to the declared configs.
     */
    private void configureMixinManifestAttribute() {
        // Registered unconditionally, and it is the attribute *value* that decides whether the attribute is written:
        // Gradle skips a manifest attribute whose provider has no value. Reading the toggle here instead would tie the
        // outcome to the order in which the build and the plugin touch it.
        var joinedConfigs = getConfigs().map(configs -> String.join(",", configs));
        // An unset property is a provider without a value, which is how "leave the attribute out" is expressed. Neither
        // provider may capture this extension, or the jar task would drag it into the configuration cache.
        Provider<String> noAttribute = project.getObjects().property(String.class);
        var configsAttribute = getWriteConfigsToJarManifest()
                .flatMap(write -> write ? joinedConfigs : noAttribute);
        project.getTasks().named(getMainSourceSet().getJarTaskName(), Jar.class).configure(jar -> jar.getManifest()
                .attributes(Map.of("MixinConfigs", configsAttribute)));
    }

    private SourceSet getMainSourceSet() {
        return project.getExtensions().getByType(org.gradle.api.plugins.JavaPluginExtension.class)
                .getSourceSets().getByName(SourceSet.MAIN_SOURCE_SET_NAME);
    }
}
