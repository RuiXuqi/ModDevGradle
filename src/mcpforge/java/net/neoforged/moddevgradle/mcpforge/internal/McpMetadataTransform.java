package net.neoforged.moddevgradle.mcpforge.internal;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import javax.inject.Inject;
import net.neoforged.moddevgradle.legacyforge.internal.LegacyMetadataTransform;
import net.neoforged.moddevgradle.legacyforge.internal.LegacyMetadataVariants;
import org.gradle.api.artifacts.CacheableRule;
import org.gradle.api.artifacts.ComponentMetadataContext;
import org.gradle.api.artifacts.ComponentMetadataRule;
import org.gradle.api.model.ObjectFactory;
import org.jetbrains.annotations.ApiStatus;

/**
 * Builds metadata for the MCP data zip that is equivalent to NeoForm's Gradle module metadata, which Gradle would
 * otherwise derive from the basically empty pom.xml MCP publishes.
 */
// The mcp_config JSON arrives as a param (PlatformMetadataRules): reading it here via RepositoryResourceAccessor would
// re-download the zip whenever the 24h external-resource cache expires, even with the rule result itself cached.
@ApiStatus.Internal
@CacheableRule
public class McpMetadataTransform implements ComponentMetadataRule {
    private final ObjectFactory objects;
    private final String expectedVersion;
    private final String configJson;

    @Inject
    public McpMetadataTransform(ObjectFactory objects, String expectedVersion, String configJson) {
        this.objects = objects;
        this.expectedVersion = expectedVersion;
        this.configJson = configJson;
    }

    @Override
    public void execute(ComponentMetadataContext context) {
        // The metadata was bootstrapped for the pinned MCP version only; leave other versions untouched.
        if (!context.getDetails().getId().getVersion().equals(expectedVersion)) {
            return;
        }
        LegacyMetadataVariants.addMcpVariants(context, objects, new Gson().fromJson(configJson, JsonObject.class));
        LegacyMetadataTransform.disableImplicitVariants(context, "apiElements", "runtimeElements");
    }
}
