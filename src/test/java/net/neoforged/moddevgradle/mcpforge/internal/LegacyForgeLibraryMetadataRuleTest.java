package net.neoforged.moddevgradle.mcpforge.internal;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class LegacyForgeLibraryMetadataRuleTest {
    @Test
    void normalizesObsoleteForge1122ScalaLibraries() {
        assertThat(LegacyForgeLibraryMetadataRule.normalizeLibraryNotation(
                "org.scala-lang.plugins:scala-continuations-library_2.11:1.0.2_mc")).isNull();
        assertThat(LegacyForgeLibraryMetadataRule.normalizeLibraryNotation(
                "org.scala-lang.plugins:scala-continuations-plugin_2.11.1:1.0.2_mc")).isNull();
        assertThat(LegacyForgeLibraryMetadataRule.normalizeLibraryNotation(
                "org.scala-lang:scala-actors-migration_2.11:1.1.0")).isNull();

        assertThat(LegacyForgeLibraryMetadataRule.normalizeLibraryNotation(
                "org.scala-lang:scala-parser-combinators_2.11:1.0.1"))
                        .isEqualTo("org.scala-lang.modules:scala-parser-combinators_2.11:1.0.1");
        assertThat(LegacyForgeLibraryMetadataRule.normalizeLibraryNotation(
                "org.scala-lang:scala-swing_2.11:1.0.1"))
                        .isEqualTo("org.scala-lang.modules:scala-swing_2.11:1.0.1");
        assertThat(LegacyForgeLibraryMetadataRule.normalizeLibraryNotation(
                "org.scala-lang:scala-xml_2.11:1.0.2"))
                        .isEqualTo("org.scala-lang.modules:scala-xml_2.11:1.0.2");
    }

    @Test
    void leavesSupportedLibrariesUnchanged() {
        assertThat(LegacyForgeLibraryMetadataRule.normalizeLibraryNotation(
                "org.scala-lang:scala-library:2.11.1"))
                        .isEqualTo("org.scala-lang:scala-library:2.11.1");
    }
}
