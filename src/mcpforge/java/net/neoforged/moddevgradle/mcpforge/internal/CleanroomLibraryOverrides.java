package net.neoforged.moddevgradle.mcpforge.internal;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.gradle.api.artifacts.ModuleDependency;

/**
 * The corrections this fork applies to the library set Cleanroom declares: the vanilla-era 1.12.2 modules its own
 * runtime supersedes never become dependencies, and the LWJGL compatibility layer takes the place of Cleanroom's own
 * implementation when mods are compiled.
 */
final class CleanroomLibraryOverrides {
    /**
     * Vanilla-era 1.12.2 libraries that Cleanroom's installer profile still lists but that must not reach a
     * development classpath. They are dropped from the compile and runtime classpaths and also excluded as
     * transitives of the loader dependency ({@link #excludeObsoleteTransitives}).
     */
    private static final Set<ModuleKey> OBSOLETE_MODULES = Set.of(
            // LWJGL 2. Cleanroom runs on LWJGL 3.4.1 plus the com.cleanroommc:lwjglx compatibility layer added
            // below, which re-implements the same org.lwjgl.* packages (LEGACY.md: "do not add LWJGL 2 or native
            // jars manually"), so keeping the 2.x jars would mean two implementations of those packages.
            new ModuleKey("org.lwjgl.lwjgl", "lwjgl"),
            new ModuleKey("org.lwjgl.lwjgl", "lwjgl-platform"),
            new ModuleKey("org.lwjgl.lwjgl", "lwjgl_util"),
            // The remaining six are vanilla launcher libraries at their pre-1.13 coordinates, superseded by the
            // Cleanroom runtime.
            new ModuleKey("io.netty", "netty-all"),
            new ModuleKey("oshi-project", "oshi-core"),
            new ModuleKey("net.java.jutils", "jutils"),
            new ModuleKey("com.mojang", "patchy"),
            new ModuleKey("com.ibm.icu", "icu4j-core-mojang"),
            new ModuleKey("net.java.dev.jna", "platform"));

    private static final String LWJGLX_COMPATIBILITY = "com.cleanroommc:lwjglx:1.0.0";
    private static final ModuleKey LWJGLX = new ModuleKey("com.cleanroommc", "lwjglx");
    private static final ModuleKey LWJGLXX = new ModuleKey("com.cleanroommc", "lwjglxx");

    private CleanroomLibraryOverrides() {}

    /** Whether one of the libraries Cleanroom declares is dropped before it can become a dependency. */
    static boolean drops(CleanroomMetadata.Artifact artifact) {
        var module = ModuleKey.of(artifact);
        // The version Cleanroom declares for the compatibility layer is dropped too; compileNotations pins its own.
        return OBSOLETE_MODULES.contains(module) || LWJGLX.equals(module);
    }

    static void excludeObsoleteTransitives(ModuleDependency dependency) {
        for (var module : OBSOLETE_MODULES) {
            dependency.exclude(Map.of("group", module.group(), "module", module.name()));
        }
    }

    /**
     * The compile-classpath notations of the plain libraries, with Cleanroom's own {@code lwjglxx} replaced by the
     * pinned {@code com.cleanroommc:lwjglx} compatibility layer.
     */
    static List<String> compileNotations(Collection<CleanroomMetadata.Artifact> plainLibraries) {
        var notations = plainLibraries.stream()
                .filter(artifact -> !LWJGLXX.equals(ModuleKey.of(artifact)))
                .map(CleanroomMetadata.Artifact::moduleNotation)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        notations.add(LWJGLX_COMPATIBILITY);
        return List.copyOf(notations);
    }
}
