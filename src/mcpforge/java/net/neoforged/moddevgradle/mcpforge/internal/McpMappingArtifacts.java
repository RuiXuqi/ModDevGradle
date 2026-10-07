package net.neoforged.moddevgradle.mcpforge.internal;

import net.neoforged.moddevgradle.internal.ModDevArtifactsWorkflow;
import org.gradle.api.file.RegularFile;
import org.gradle.api.provider.Provider;

/**
 * The mapping files of the MCP toolchain, requested from the artifacts workflow.
 * 
 * @param namedToIntermediate         MCP names to SRG, as requested artifact.
 * @param intermediateToNamed         SRG to MCP names, as requested artifact.
 * @param intermediateToNamedPath     Path of {@link #intermediateToNamed()}, in SRG (Mixin does not read TSRG).
 * @param intermediateToNamedTsrgPath TSRG form of {@link #intermediateToNamed()} for platforms that speak TSRG.
 * @param mappingsCsv                 MCP name CSVs (methods/fields/params), as requested artifact.
 * @param mappingsCsvPath             Path of {@link #mappingsCsv()}.
 * @param notchToIntermediate         Obfuscated names to SRG, as requested artifact.
 */
record McpMappingArtifacts(
        Provider<RegularFile> namedToIntermediate,
        Provider<RegularFile> intermediateToNamed,
        Provider<RegularFile> intermediateToNamedPath,
        Provider<RegularFile> intermediateToNamedTsrgPath,
        Provider<RegularFile> mappingsCsv,
        Provider<RegularFile> mappingsCsvPath,
        Provider<RegularFile> notchToIntermediate) {
    static McpMappingArtifacts request(ModDevArtifactsWorkflow artifacts) {
        var namedToIntermediate = artifacts.requestAdditionalMinecraftArtifact(
                "namedToIntermediaryMappingSrg", "namedToIntermediate.srg");
        var intermediateToNamedPath = artifacts.artifactsBuildDir().map(dir -> dir.file("intermediateToNamed.srg"));
        var intermediateToNamed = artifacts.requestAdditionalMinecraftArtifact(
                "intermediaryToNamedMapping", intermediateToNamedPath);
        var intermediateToNamedTsrgPath = artifacts.artifactsBuildDir()
                .map(dir -> dir.file("intermediateToNamed.tsrg"));
        // Requested for the file alone: every consumer of the TSRG mapping takes it by path.
        artifacts.requestAdditionalMinecraftArtifact("intermediaryToNamedMappingTsrg", intermediateToNamedTsrgPath);
        var mappingsCsvPath = artifacts.artifactsBuildDir().map(dir -> dir.file("intermediateToNamed.zip"));
        var mappingsCsv = artifacts.requestAdditionalMinecraftArtifact("csvMapping", mappingsCsvPath);
        var notchToIntermediate = artifacts.requestAdditionalMinecraftArtifact(
                "notchToIntermediaryMapping", "notchToIntermediate.srg");
        return new McpMappingArtifacts(
                namedToIntermediate,
                intermediateToNamed,
                intermediateToNamedPath,
                intermediateToNamedTsrgPath,
                mappingsCsv,
                mappingsCsvPath,
                notchToIntermediate);
    }
}
