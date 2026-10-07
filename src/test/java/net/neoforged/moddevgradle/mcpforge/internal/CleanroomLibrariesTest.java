package net.neoforged.moddevgradle.mcpforge.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.neoforged.moddevgradle.internal.utils.OperatingSystem;
import org.gradle.api.GradleException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class CleanroomLibrariesTest {
    @ParameterizedTest
    @CsvSource({
            "WINDOWS, amd64, natives-windows",
            "WINDOWS, aarch64, natives-windows-arm64",
            "LINUX, x86_64, natives-linux",
            "LINUX, arm64, natives-linux-arm64",
            "MACOS, x86_64, natives-macos",
            "MACOS, aarch64, natives-macos-arm64"
    })
    void selectsOneLwjglNativePerModule(OperatingSystem operatingSystem, String osArch, String expectedClassifier) {
        var userdev = new CleanroomMetadata.Userdev(
                true,
                "example:mcp:1",
                "example:cleanroom:1:universal",
                "example:cleanroom:1:sources",
                List.of(),
                List.of("org.lwjgl:lwjgl:3.4.1:unsafe", "org.lwjgl:lwjgl-glfw:3.4.1"),
                2);
        var installer = new CleanroomMetadata.Installer(lwjglNativeCandidates("lwjgl", "lwjgl-glfw"));

        var selection = CleanroomLibraries.of(
                userdev,
                installer,
                NativePlatform.from(operatingSystem, osArch));

        assertThat(selection.runtimeNormalLibraries()).isEmpty();
        assertThat(selection.nativeLibraries())
                .extracting(LwjglNativeDependency::baseNotation)
                .containsExactlyInAnyOrder("org.lwjgl:lwjgl:3.4.1", "org.lwjgl:lwjgl-glfw:3.4.1");
        assertThat(selection.nativeLibraries())
                .extracting(LwjglNativeDependency::classifier)
                .containsOnly(expectedClassifier);
    }

    @Test
    void appliesInstallerRulesAndOmitsObsoleteVanillaConflicts() {
        var userdev = new CleanroomMetadata.Userdev(
                true,
                "example:mcp:1",
                "example:cleanroom:1:universal",
                "example:cleanroom:1:sources",
                List.of(),
                List.of(
                        "example:modern:2",
                        "org.lwjgl.lwjgl:lwjgl-platform:2.8.3",
                        "net.java.jutils:jutils:1.0.0",
                        "com.mojang:patchy:1.3.9",
                        "net.java.dev.jna:platform:3.4.0",
                        "com.cleanroommc:lwjglx:1.0.0"),
                2);
        var installer = new CleanroomMetadata.Installer(List.of(
                library("example:modern:1"),
                library("com.mojang:authlib:1.5.25"),
                library("com.paulscode:librarylwjglopenal:20100824"),
                library("org.lwjgl.lwjgl:lwjgl:2.8.3"),
                library("org.lwjgl.lwjgl:lwjgl-platform:2.8.3"),
                library("org.lwjgl.lwjgl:lwjgl_util:2.8.3"),
                library("io.netty:netty-all:4.1.9.Final"),
                library("oshi-project:oshi-core:1.1"),
                library("net.java.jutils:jutils:1.0.0"),
                library("com.mojang:patchy:1.3.9"),
                library("com.ibm.icu:icu4j-core-mojang:51.2"),
                library("net.java.dev.jna:platform:3.4.0"),
                library("com.cleanroommc:lwjglx:1.0.0"),
                library("com.cleanroommc:cleanroom:0.5.17-alpha"),
                new CleanroomMetadata.InstallerLibrary(
                        "example:not-arm-mac:1",
                        List.of(
                                new CleanroomMetadata.Rule("allow", null),
                                new CleanroomMetadata.Rule(
                                        "disallow",
                                        new CleanroomMetadata.OperatingSystem("osx-arm64")))),
                new CleanroomMetadata.InstallerLibrary(
                        "example:arm-mac:1",
                        List.of(new CleanroomMetadata.Rule(
                                "allow",
                                new CleanroomMetadata.OperatingSystem("osx-arm64"))))));

        var selection = CleanroomLibraries.of(
                userdev,
                installer,
                NativePlatform.from(OperatingSystem.MACOS, "aarch64"));

        assertThat(selection.runtimeNormalLibraries())
                .containsExactlyInAnyOrder(
                        "example:modern:2",
                        "com.mojang:authlib:1.5.25",
                        "com.paulscode:librarylwjglopenal:20100824",
                        "example:arm-mac:1")
                .noneMatch(CleanroomLibrariesTest::isRuntimeExcludedLibrary)
                .noneMatch(library -> library.startsWith("com.cleanroommc:cleanroom:"));
    }

    private static boolean isRuntimeExcludedLibrary(String notation) {
        return notation.startsWith("org.lwjgl.lwjgl:")
                || notation.startsWith("io.netty:netty-all:")
                || notation.startsWith("oshi-project:oshi-core:")
                || notation.startsWith("net.java.jutils:jutils:")
                || notation.startsWith("com.mojang:patchy:")
                || notation.startsWith("com.ibm.icu:icu4j-core-mojang:")
                || notation.startsWith("net.java.dev.jna:platform:")
                || notation.startsWith("com.cleanroommc:lwjglx:");
    }

    @Test
    void selectsMappedTextToSpeechNativeForExtraction() {
        var userdev = emptyUserdev();
        var textToSpeechRules = List.of(
                new CleanroomMetadata.Rule("allow", null),
                new CleanroomMetadata.Rule(
                        "disallow",
                        new CleanroomMetadata.OperatingSystem("osx-arm64")));
        var installer = new CleanroomMetadata.Installer(List.of(
                new CleanroomMetadata.InstallerLibrary(
                        "com.mojang:text2speech:1.10.3",
                        textToSpeechRules),
                new CleanroomMetadata.InstallerLibrary(
                        "com.mojang:text2speech:1.10.3",
                        textToSpeechRules,
                        Map.of(
                                "linux", "natives-linux",
                                "windows", "natives-windows"))));

        var selection = CleanroomLibraries.of(
                userdev,
                installer,
                NativePlatform.from(OperatingSystem.WINDOWS, "amd64"));

        assertThat(selection.runtimeNormalLibraries())
                .containsExactly("com.mojang:text2speech:1.10.3");
        assertThat(selection.extractedNativeLibraries())
                .containsExactly(new ExtractedNativeDependency(
                        "com.mojang:text2speech:1.10.3",
                        "natives-windows"));
        assertThat(selection.nativeLibraries()).isEmpty();
    }

    @Test
    void expandsArchitecturePlaceholderInMappedNativeClassifier() {
        var userdev = emptyUserdev();
        var installer = new CleanroomMetadata.Installer(List.of(
                new CleanroomMetadata.InstallerLibrary(
                        "com.mojang:text2speech:1",
                        List.of(),
                        Map.of("windows", "natives-windows-${arch}"))));

        var selection = CleanroomLibraries.of(
                userdev,
                installer,
                NativePlatform.from(OperatingSystem.WINDOWS, "amd64"));

        assertThat(selection.extractedNativeLibraries())
                .containsExactly(new ExtractedNativeDependency(
                        "com.mojang:text2speech:1",
                        "natives-windows-64"));
    }

    @Test
    void omitsExtractedNativeWhenThePlatformHasNoMapping() {
        var userdev = emptyUserdev();
        var installer = new CleanroomMetadata.Installer(List.of(
                new CleanroomMetadata.InstallerLibrary(
                        "com.mojang:text2speech:1.10.3",
                        List.of(),
                        Map.of("windows", "natives-windows"))));

        var selection = CleanroomLibraries.of(
                userdev,
                installer,
                NativePlatform.from(OperatingSystem.LINUX, "amd64"));

        assertThat(selection.runtimeNormalLibraries()).containsExactly("com.mojang:text2speech:1.10.3");
        assertThat(selection.extractedNativeLibraries()).isEmpty();
    }

    @Test
    void appliesRulesBeforeSelectingExtractedNative() {
        var userdev = emptyUserdev();
        var installer = new CleanroomMetadata.Installer(List.of(
                new CleanroomMetadata.InstallerLibrary(
                        "com.mojang:text2speech:1.10.3",
                        List.of(new CleanroomMetadata.Rule(
                                "allow",
                                new CleanroomMetadata.OperatingSystem("windows"))),
                        Map.of(
                                "windows", "natives-windows",
                                "linux", "natives-linux"))));

        var selection = CleanroomLibraries.of(
                userdev,
                installer,
                NativePlatform.from(OperatingSystem.LINUX, "amd64"));

        assertThat(selection.runtimeNormalLibraries()).isEmpty();
        assertThat(selection.extractedNativeLibraries()).isEmpty();
    }

    @Test
    void ignoresObjcBridgeNativeMapping() {
        var userdev = emptyUserdev();
        var installer = new CleanroomMetadata.Installer(List.of(
                new CleanroomMetadata.InstallerLibrary(
                        "ca.weblite:java-objc-bridge:1.0.0",
                        List.of(),
                        Map.of("osx", "natives-osx"))));

        var selection = CleanroomLibraries.of(
                userdev,
                installer,
                NativePlatform.from(OperatingSystem.MACOS, "amd64"));

        assertThat(selection.runtimeNormalLibraries()).containsExactly("ca.weblite:java-objc-bridge:1.0.0");
        assertThat(selection.extractedNativeLibraries()).isEmpty();
    }

    @Test
    void selectsMacosNativeClassifierWithoutNormalizingInstallerValue() {
        var installer = new CleanroomMetadata.Installer(List.of(
                new CleanroomMetadata.InstallerLibrary(
                        "com.mojang:text2speech:1.10.3",
                        List.of(),
                        Map.of("osx", "natives-macos"))));

        var selection = CleanroomLibraries.of(
                emptyUserdev(),
                installer,
                NativePlatform.from(OperatingSystem.MACOS, "x86_64"));

        assertThat(selection.extractedNativeLibraries())
                .containsExactly(new ExtractedNativeDependency(
                        "com.mojang:text2speech:1.10.3",
                        "natives-macos"));
    }

    @Test
    void failsWhenInstallerHasNoNativeForTheSelectedArchitecture() {
        var userdev = new CleanroomMetadata.Userdev(
                true,
                "example:mcp:1",
                "example:cleanroom:1:universal",
                "example:cleanroom:1:sources",
                List.of(),
                List.of("org.lwjgl:lwjgl:3.4.1:unsafe"),
                2);
        var installer = new CleanroomMetadata.Installer(List.of(
                new CleanroomMetadata.InstallerLibrary(
                        "org.lwjgl:lwjgl:3.4.1:natives-windows",
                        List.of(new CleanroomMetadata.Rule(
                                "allow",
                                new CleanroomMetadata.OperatingSystem("windows"))))));

        assertThatThrownBy(() -> CleanroomLibraries.of(
                userdev,
                installer,
                NativePlatform.from(OperatingSystem.LINUX, "amd64")))
                        .hasMessageContaining("natives-linux")
                        .hasMessageContaining("natives-windows");
    }

    @Test
    void rejectsUnknownHostArchitectures() {
        // Unknown operating systems are rejected by OperatingSystem.current(); only the architecture is parsed here.
        assertThatThrownBy(() -> NativePlatform.from(OperatingSystem.LINUX, "riscv64"))
                .isInstanceOf(GradleException.class)
                .hasMessageContaining("riscv64");
        assertThatThrownBy(() -> NativePlatform.from(OperatingSystem.WINDOWS, "x86"))
                .isInstanceOf(GradleException.class)
                .hasMessageContaining("x86");
    }

    @Test
    void mapsEveryHostOperatingSystemToANativeClassifier() {
        var classifiers = new ArrayList<String>();
        for (var operatingSystem : OperatingSystem.values()) {
            classifiers.add(NativePlatform.from(operatingSystem, "amd64").classifier());
        }

        assertThat(classifiers).containsExactlyInAnyOrder("natives-windows", "natives-linux", "natives-macos");
    }

    @Test
    void keepsLwjglxxAtRuntimeAndReplacesItWithLwjglxForCompilation() {
        var userdev = new CleanroomMetadata.Userdev(
                true,
                "example:mcp:1",
                "example:cleanroom:1:universal",
                "example:cleanroom:1:sources",
                List.of(),
                List.of("example:runtime:1", "com.cleanroommc:lwjglxx:1.1.21"),
                2);

        var selection = CleanroomLibraries.of(
                userdev,
                new CleanroomMetadata.Installer(List.of()),
                NativePlatform.from(OperatingSystem.WINDOWS, "amd64"));

        assertThat(selection.runtimeNormalLibraries())
                .containsExactly("example:runtime:1", "com.cleanroommc:lwjglxx:1.1.21");
        assertThat(selection.compileNormalLibraries())
                .containsExactly("example:runtime:1", "com.cleanroommc:lwjglx:1.0.0");
    }

    @Test
    void separatesNativeVariantDependenciesFromNormalRuntimeLibraries() {
        var userdev = new CleanroomMetadata.Userdev(
                true,
                "example:mcp:1",
                "example:cleanroom:1:universal",
                "example:cleanroom:1:sources",
                List.of(),
                List.of("org.lwjgl:lwjgl:3.4.1:unsafe", "org.lwjgl:lwjgl-glfw:3.4.1", "example:runtime:1"),
                2);
        var installer = new CleanroomMetadata.Installer(lwjglNativeCandidates("lwjgl", "lwjgl-glfw"));

        var selection = CleanroomLibraries.of(
                userdev,
                installer,
                NativePlatform.from(OperatingSystem.WINDOWS, "amd64"));

        assertThat(selection.runtimeNormalLibraries()).containsExactly("example:runtime:1");
        assertThat(selection.compileNormalLibraries())
                .containsExactly("example:runtime:1", "com.cleanroommc:lwjglx:1.0.0");
        assertThat(selection.nativeLibraries())
                .extracting(LwjglNativeDependency::baseNotation)
                .containsExactlyInAnyOrder("org.lwjgl:lwjgl:3.4.1", "org.lwjgl:lwjgl-glfw:3.4.1");
        assertThat(selection.nativeLibraries())
                .filteredOn(dependency -> dependency.baseNotation().equals("org.lwjgl:lwjgl:3.4.1"))
                .extracting(LwjglNativeDependency::baseClassifier)
                .containsExactly("unsafe");
        assertThat(selection.nativeLibraries())
                .filteredOn(dependency -> dependency.baseNotation().equals("org.lwjgl:lwjgl-glfw:3.4.1"))
                .extracting(LwjglNativeDependency::baseClassifier)
                .containsExactly((String) null);
        assertThat(selection.nativeLibraries())
                .extracting(LwjglNativeDependency::classifier)
                .containsOnly("natives-windows");
    }

    private static CleanroomMetadata.InstallerLibrary library(String notation) {
        return new CleanroomMetadata.InstallerLibrary(notation, List.of());
    }

    private static CleanroomMetadata.Userdev emptyUserdev() {
        return new CleanroomMetadata.Userdev(
                true,
                "example:mcp:1",
                "example:cleanroom:1:universal",
                "example:cleanroom:1:sources",
                List.of(),
                List.of(),
                2);
    }

    private static List<CleanroomMetadata.InstallerLibrary> lwjglNativeCandidates(String... modules) {
        var result = new ArrayList<CleanroomMetadata.InstallerLibrary>();
        for (var module : modules) {
            addNative(result, module, "natives-windows", "windows");
            addNative(result, module, "natives-windows-arm64", "windows");
            addNative(result, module, "natives-linux", "linux");
            addNative(result, module, "natives-linux-arm64", "linux");
            addNative(result, module, "natives-macos", "osx");
            addNative(result, module, "natives-macos-arm64", "osx");
        }
        return result;
    }

    private static void addNative(
            List<CleanroomMetadata.InstallerLibrary> result,
            String module,
            String classifier,
            String osName) {
        result.add(new CleanroomMetadata.InstallerLibrary(
                "org.lwjgl:%s:3.4.1:%s".formatted(module, classifier),
                List.of(new CleanroomMetadata.Rule(
                        "allow",
                        new CleanroomMetadata.OperatingSystem(osName)))));
    }
}
