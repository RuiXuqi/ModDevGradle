package net.neoforged.moddevgradle.mcpforge.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.gradle.api.InvalidUserCodeException;
import org.junit.jupiter.api.Test;

class CleanroomMetadataTest {
    @Test
    void parsesUserdevCoordinatesAndArrayFields() {
        var metadata = CleanroomMetadata.parseUserdev("""
                {
                  "notchObf": true,
                  "mcp": "de.oceanlabs.mcp:mcp_config:1.12.2-20260220.202731@zip",
                  "universal": "com.cleanroommc:cleanroom:0.5.17-alpha:universal@jar",
                  "sources": "com.cleanroommc:cleanroom:0.5.17-alpha:sources@jar",
                  "ats": ["ats/forge_at.cfg"],
                  "libraries": ["com.cleanroommc:lwjglxx:1.1.21", "org.lwjgl:lwjgl:3.4.1:unsafe"],
                  "spec": 2
                }
                """);

        assertThat(metadata.notchObf()).isTrue();
        assertThat(metadata.mcp()).isEqualTo("de.oceanlabs.mcp:mcp_config:1.12.2-20260220.202731@zip");
        assertThat(metadata.universal()).endsWith(":universal@jar");
        assertThat(metadata.sources()).endsWith(":sources@jar");
        assertThat(metadata.ats()).containsExactly("ats/forge_at.cfg");
        assertThat(metadata.libraries()).containsExactly(
                "com.cleanroommc:lwjglxx:1.1.21", "org.lwjgl:lwjgl:3.4.1:unsafe");
        assertThat(metadata.spec()).isEqualTo(2);
    }

    @Test
    void parsesInstallerRulesAsObjects() {
        var metadata = CleanroomMetadata.parseInstaller("""
                {
                  "libraries": [
                    {"name": "org.lwjgl:lwjgl:3.4.1:natives-windows-arm64", "rules": [{"action": "allow", "os": {"name": "windows"}}]},
                    {"name": "com.cleanroommc:cleanroom:0.5.17-alpha", "rules": [{"action": "allow"}]}
                  ]
                }
                """);

        assertThat(metadata.libraries()).extracting(CleanroomMetadata.InstallerLibrary::name)
                .containsExactly(
                        "org.lwjgl:lwjgl:3.4.1:natives-windows-arm64",
                        "com.cleanroommc:cleanroom:0.5.17-alpha");
        assertThat(metadata.libraries().get(0).rules().get(0).os().name()).isEqualTo("windows");
    }

    @Test
    void parsesInstallerNativeClassifierMappings() {
        var metadata = CleanroomMetadata.parseInstaller("""
                {
                  "libraries": [
                    {
                      "name": "com.mojang:text2speech:1.10.3",
                      "natives": {
                        "linux": "natives-linux",
                        "windows": "natives-windows"
                      }
                    },
                    {"name": "example:library:1"}
                  ]
                }
                """);

        assertThat(metadata.libraries().get(0).natives())
                .containsExactlyInAnyOrderEntriesOf(java.util.Map.of(
                        "linux", "natives-linux",
                        "windows", "natives-windows"));
        assertThat(metadata.libraries().get(1).natives()).isEmpty();
    }

    @Test
    void fillsInOptionalUserdevArrays() {
        var metadata = CleanroomMetadata.parseUserdev("""
                {
                  "mcp": "de.oceanlabs.mcp:mcp_config:1.12.2-20260220.202731@zip",
                  "universal": "com.cleanroommc:cleanroom:0.5.17-alpha:universal@jar",
                  "sources": "com.cleanroommc:cleanroom:0.5.17-alpha:sources@jar",
                  "spec": 2
                }
                """);

        assertThat(metadata.ats()).isEmpty();
        assertThat(metadata.libraries()).isEmpty();
    }

    @Test
    void rejectsUserdevMetadataWithoutTheRequiredCoordinates() {
        var error = assertThrows(
                InvalidUserCodeException.class,
                () -> CleanroomMetadata.parseUserdev("{\"spec\": 2}"));

        assertThat(error)
                .hasMessageContaining("userdev metadata")
                .hasMessageContaining("cleanroomVersion");
    }

    @Test
    void rejectsInstallerLibrariesWithoutAName() {
        var error = assertThrows(
                InvalidUserCodeException.class,
                () -> CleanroomMetadata.parseInstaller("{\"libraries\": [{\"rules\": []}]}"));

        assertThat(error)
                .hasMessageContaining("installer metadata")
                .hasMessageContaining("cleanroomVersion");
    }

    @Test
    void derivesClassifierFileNamesFromDeclaredCoordinates() {
        assertThat(CleanroomMetadata.artifact(
                "com.cleanroommc:cleanroom:0.5.17-alpha:universal@jar")
                .fileNameFor("com.cleanroommc", "cleanroom", "0.5.17-alpha"))
                        .isEqualTo("cleanroom-0.5.17-alpha-universal.jar");
        assertThat(CleanroomMetadata.artifact(
                "de.oceanlabs.mcp:mcp_config:1.12.2-20260220.202731@zip")
                .moduleNotation())
                        .isEqualTo("de.oceanlabs.mcp:mcp_config:1.12.2-20260220.202731");
    }
}
