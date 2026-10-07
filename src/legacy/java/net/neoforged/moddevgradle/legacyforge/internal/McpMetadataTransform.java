package net.neoforged.moddevgradle.legacyforge.internal;

import com.google.gson.JsonObject;
import javax.inject.Inject;
import org.gradle.api.artifacts.CacheableRule;
import org.gradle.api.artifacts.ComponentMetadataContext;
import org.gradle.api.artifacts.repositories.RepositoryResourceAccessor;
import org.gradle.api.model.ObjectFactory;

/**
 * Given an implicit Metadata object by Gradle (which results from reading in a pom.xml from Maven for MCP data,
 * which is basically empty), we build metadata that is equivalent to NeoForms Gradle module metadata.
 * <p>
 * Example for NeoForm:
 * https://maven.neoforged.net/releases/net/neoforged/neoform/1.21-20240613.152323/neoform-1.21-20240613.152323.module
 */
@CacheableRule
class McpMetadataTransform extends LegacyMetadataTransform {
    @Inject
    public McpMetadataTransform(ObjectFactory objects, RepositoryResourceAccessor repositoryResourceAccessor) {
        super(objects, repositoryResourceAccessor);
    }

    @Override
    public void execute(ComponentMetadataContext context) {
        executeWithConfig(context, createPath(context, "", "zip"));
    }

    @Override
    protected void adaptWithConfig(ComponentMetadataContext context, JsonObject config) {
        LegacyMetadataVariants.addMcpVariants(context, objects, config);
    }
}
