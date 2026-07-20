package net.neoforged.moddevgradle.mcpforge.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class CleanroomRuntimeLibrarySelectorTest {
    @ParameterizedTest
    @CsvSource({
            "Windows 11, amd64, natives-windows",
            "Windows 11, aarch64, natives-windows-arm64",
            "Linux, x86_64, natives-linux",
            "Linux, arm64, natives-linux-arm64",
            "Mac OS X, x86_64, natives-macos",
            "Mac OS X, aarch64, natives-macos-arm64"
    })
    void selectsOneLwjglNativePerModule(String osName, String osArch, String expectedClassifier) {
        var userdev = new CleanroomMetadata.Userdev(
                true,
                "example:mcp:1",
                "example:cleanroom:1:universal",
                "example:cleanroom:1:sources",
                List.of(),
                List.of("org.lwjgl:lwjgl:3.4.1:unsafe", "org.lwjgl:lwjgl-glfw:3.4.1"),
                2);
        var installer = new CleanroomMetadata.Installer(lwjglNativeCandidates("lwjgl", "lwjgl-glfw"));

        var selection = CleanroomRuntimeLibrarySelector.selectRuntime(
                userdev,
                installer,
                NativePlatform.from(osName, osArch));

        assertThat(selection.normalLibraries()).isEmpty();
        assertThat(selection.nativeLibraries())
                .extracting(CleanroomRuntimeLibrarySelector.NativeDependency::baseNotation)
                .containsExactlyInAnyOrder("org.lwjgl:lwjgl:3.4.1", "org.lwjgl:lwjgl-glfw:3.4.1");
        assertThat(selection.nativeLibraries())
                .extracting(CleanroomRuntimeLibrarySelector.NativeDependency::classifier)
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
                List.of("example:modern:2"),
                2);
        var installer = new CleanroomMetadata.Installer(List.of(
                library("example:modern:1"),
                library("com.mojang:authlib:1.5.25"),
                library("com.paulscode:librarylwjglopenal:20100824"),
                library("org.lwjgl.lwjgl:lwjgl:2.8.3"),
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

        var selection = CleanroomRuntimeLibrarySelector.selectRuntime(
                userdev,
                installer,
                NativePlatform.from("Mac OS X", "aarch64"));

        assertThat(selection.normalLibraries())
                .containsExactlyInAnyOrder(
                        "example:modern:2",
                        "com.mojang:authlib:1.5.25",
                        "com.paulscode:librarylwjglopenal:20100824",
                        "example:arm-mac:1")
                .noneMatch(library -> library.startsWith("org.lwjgl.lwjgl:"))
                .noneMatch(library -> library.startsWith("com.cleanroommc:cleanroom:"));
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

        assertThatThrownBy(() -> CleanroomRuntimeLibrarySelector.selectRuntime(
                userdev,
                installer,
                NativePlatform.from("Linux", "amd64")))
                        .hasMessageContaining("natives-linux")
                        .hasMessageContaining("natives-windows");
    }

    @Test
    void rejectsUnknownHostPlatforms() {
        assertThatThrownBy(() -> NativePlatform.from("Plan 9", "amd64"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Plan 9");
        assertThatThrownBy(() -> NativePlatform.from("Linux", "riscv64"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("riscv64");
        assertThatThrownBy(() -> NativePlatform.from("Windows", "x86"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("x86");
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

        var selection = CleanroomRuntimeLibrarySelector.selectRuntime(
                userdev,
                installer,
                NativePlatform.from("Windows", "amd64"));

        assertThat(selection.normalLibraries()).containsExactly("example:runtime:1");
        assertThat(selection.nativeLibraries())
                .extracting(CleanroomRuntimeLibrarySelector.NativeDependency::baseNotation)
                .containsExactlyInAnyOrder("org.lwjgl:lwjgl:3.4.1", "org.lwjgl:lwjgl-glfw:3.4.1");
        assertThat(selection.nativeLibraries())
                .filteredOn(dependency -> dependency.baseNotation().equals("org.lwjgl:lwjgl:3.4.1"))
                .extracting(CleanroomRuntimeLibrarySelector.NativeDependency::baseClassifier)
                .containsExactly("unsafe");
        assertThat(selection.nativeLibraries())
                .filteredOn(dependency -> dependency.baseNotation().equals("org.lwjgl:lwjgl-glfw:3.4.1"))
                .extracting(CleanroomRuntimeLibrarySelector.NativeDependency::baseClassifier)
                .containsExactly((String) null);
        assertThat(selection.nativeLibraries())
                .extracting(CleanroomRuntimeLibrarySelector.NativeDependency::classifier)
                .containsOnly("natives-windows");
    }

    private static CleanroomMetadata.InstallerLibrary library(String notation) {
        return new CleanroomMetadata.InstallerLibrary(notation, List.of());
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
