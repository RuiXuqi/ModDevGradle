package net.neoforged.moddevgradle.mcpforge.internal;

import java.util.ArrayList;
import java.util.List;
import net.neoforged.moddevgradle.internal.ModdingDependencies;
import org.gradle.api.artifacts.Configuration;
import org.gradle.api.artifacts.ExternalModuleDependency;
import org.gradle.api.artifacts.ModuleDependency;
import org.gradle.api.artifacts.dsl.DependencyFactory;

final class Lwjgl2Natives {
    /**
     * The Apple Silicon replacement for vanilla 1.12.2's LWJGL 2 stack. Mojang's LWJGL 2 natives are x86_64-only,
     * so an arm64 JVM cannot load them; the MinecraftMachina rebuilds are the arm64-capable substitute, fetched
     * from the two dedicated repositories in {@code ResolvedMcpPlatform.RequiredRepository}
     * ({@code APPLE_SILICON_LWJGL2}, {@code JAVA_OBJECTIVE_C_BRIDGE}). Every entry is added non-transitively and
     * every module named here is excluded from the game's classpath by {@link #REPLACED_MODULES}.
     */
    static final List<String> APPLE_NATIVE_REPLACEMENT_DEPENDENCIES = List.of(
            // Stock 1.12.2 coordinates, re-declared only because the exclusions below remove the whole
            // org.lwjgl.lwjgl group, which would otherwise take these classifier-free base jars with it.
            "org.lwjgl.lwjgl:lwjgl:2.9.4-nightly-20150209",
            "org.lwjgl.lwjgl:lwjgl_util:2.9.4-nightly-20150209",
            // The MinecraftMachina rebuild of the native bundle: the one artifact that actually carries the arm64
            // macOS dylib. McpForgeModDevPlugin re-extracts liblwjgl.dylib from it under the jnilib name, because
            // LWJGL 2 only loads the jnilib spelling on macOS.
            "org.lwjgl.lwjgl:lwjgl-platform:2.9.4-nightly-20150209-mmachina.2:natives-osx@jar",
            // The arm64 counterpart of vanilla's Objective-C bridge, from the matching MinecraftMachina release.
            "ca.weblite:java-objc-bridge:1.1.0-mmachina.1",
            "com.mojang:text2speech:1.11.3");

    /**
     * The Mojang-supplied modules that the Apple Silicon replacement above takes the place of. Exclusions apply
     * per module, so this list mirrors the five entries above one for one: removing Mojang's copies is what lets
     * the replacement win, and a module excluded here without being re-declared above would vanish from the
     * classpath entirely.
     */
    private static final List<ModdingDependencies.ModuleExclusion> REPLACED_MODULES = List.of(
            new ModdingDependencies.ModuleExclusion("org.lwjgl.lwjgl", "lwjgl"),
            new ModdingDependencies.ModuleExclusion("org.lwjgl.lwjgl", "lwjgl_util"),
            new ModdingDependencies.ModuleExclusion("org.lwjgl.lwjgl", "lwjgl-platform"),
            new ModdingDependencies.ModuleExclusion("ca.weblite", "java-objc-bridge"),
            new ModdingDependencies.ModuleExclusion("com.mojang", "text2speech"));

    private Lwjgl2Natives() {}

    /**
     * The replacement libraries that have to be placed on the game's classpath, or an empty list if the current
     * platform does not need the replacement.
     */
    static List<ModuleDependency> replacementGameLibraries(DependencyFactory dependencyFactory, String minecraftVersion) {
        return replacementGameLibraries(dependencyFactory, minecraftVersion, System.getProperty("os.name"), System.getProperty("os.arch"));
    }

    static List<ModuleDependency> replacementGameLibraries(DependencyFactory dependencyFactory, String minecraftVersion, String osName, String osArch) {
        if (!shouldUseAppleNativeReplacement(minecraftVersion, osName, osArch)) {
            return List.of();
        }

        var dependencies = new ArrayList<ModuleDependency>();
        for (var notation : appleNativeReplacementDependencies()) {
            var dependency = (ExternalModuleDependency) dependencyFactory.create(notation);
            dependency.setTransitive(false);
            dependencies.add(dependency);
        }
        return List.copyOf(dependencies);
    }

    /**
     * The modules that have to be excluded from the game's classpath so the replacement libraries win, or an empty
     * list if the current platform does not need the replacement.
     */
    static List<ModdingDependencies.ModuleExclusion> replacedGameLibraries(String minecraftVersion) {
        return replacedGameLibraries(minecraftVersion, System.getProperty("os.name"), System.getProperty("os.arch"));
    }

    static List<ModdingDependencies.ModuleExclusion> replacedGameLibraries(String minecraftVersion, String osName, String osArch) {
        return shouldUseAppleNativeReplacement(minecraftVersion, osName, osArch) ? REPLACED_MODULES : List.of();
    }

    static void configure(Configuration nativeLibraries, DependencyFactory dependencyFactory, String minecraftVersion) {
        configure(nativeLibraries, dependencyFactory, minecraftVersion, System.getProperty("os.name"), System.getProperty("os.arch"));
    }

    static void configure(Configuration nativeLibraries, DependencyFactory dependencyFactory, String minecraftVersion, String osName, String osArch) {
        if (shouldUseAppleNativeReplacement(minecraftVersion, osName, osArch)) {
            nativeLibraries.getDependencies().add(dependencyFactory.create("org.lwjgl.lwjgl:lwjgl-platform:2.9.4-nightly-20150209-mmachina.2:natives-osx@jar"));
        }
    }

    static List<String> appleNativeReplacementDependencies() {
        return APPLE_NATIVE_REPLACEMENT_DEPENDENCIES;
    }

    /**
     * Whether the game's LWJGL 2 stack has to be swapped for the Apple Silicon rebuild. 1.12.2 is the only version
     * reached from here that still runs on LWJGL 2, and Mojang's LWJGL 2 natives are x86_64-only, so macOS on arm64 is
     * the only host that needs the replacement. Both {@code os.arch} spellings are accepted because JVM vendors
     * disagree on {@code aarch64} versus {@code arm64}.
     */
    static boolean shouldUseAppleNativeReplacement(String minecraftVersion, String osName, String osArch) {
        return "1.12.2".equals(minecraftVersion)
                && osName.startsWith("Mac OS X")
                && ("aarch64".equals(osArch) || "arm64".equals(osArch));
    }
}
