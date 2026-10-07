package net.neoforged.moddevgradle.mcpforge.internal;

import net.neoforged.moddevgradle.internal.Branding;
import net.neoforged.moddevgradle.legacyforge.internal.MinecraftMappings;
import net.neoforged.moddevgradle.mcpforge.dsl.McpForgeExtension;
import net.neoforged.nfrtgradle.CreateMinecraftArtifacts;
import org.gradle.api.Project;

/**
 * The Access Transformers that dependency jars declare through their {@code FMLAT} manifest attribute (FG2/RFG
 * parity). They are extracted from the raw SRG jars and fed into the {@code accessTransformers} DataFileCollection, so
 * NFRT bakes them into the recompiled Minecraft source.
 */
final class DependencyAccessTransformers {
    private DependencyAccessTransformers() {}

    static void configure(Project project, McpForgeExtension extension) {
        var atScan = project.getConfigurations().create("mcpAccessTransformerScan", c -> {
            c.setDescription("Mod dependencies scanned for FMLAT access transformers (raw SRG variant, no remapping)");
            c.setCanBeConsumed(false);
            c.setCanBeResolved(true);
            c.getAttributes().attribute(
                    MinecraftMappings.ATTRIBUTE,
                    project.getObjects().named(MinecraftMappings.class, MinecraftMappings.SRG));
        });
        for (var parentName : ModDependencyClasspaths.PARENT_CONFIGURATIONS) {
            var bucket = project.getConfigurations().findByName(ModDependencyClasspaths.bucketName(parentName));
            if (bucket != null) {
                atScan.extendsFrom(bucket);
            }
        }

        var extractDepAts = project.getTasks().register(
                "extractDependencyAccessTransformers", ExtractDependencyAccessTransformers.class, task -> {
                    task.setGroup(Branding.MDG.internalTaskGroup());
                    task.setDescription("Extracts Access Transformers declared via FMLAT manifests in dependency jars (FG2/RFG parity).");
                    task.getOutputFile().set(project.getLayout().getBuildDirectory().file("moddev/dependencyATs.cfg"));
                    task.getDependencies().from(atScan);
                });

        extension.getAccessTransformers().from(extractDepAts.flatMap(ExtractDependencyAccessTransformers::getOutputFile));
        project.getTasks().withType(CreateMinecraftArtifacts.class).configureEach(t -> t.dependsOn(extractDepAts));
    }
}
