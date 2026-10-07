package net.neoforged.moddevgradle.mcpforge.internal;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import javax.inject.Inject;
import net.neoforged.moddevgradle.internal.utils.VersionCapabilitiesInternal;
import net.neoforged.moddevgradle.legacyforge.internal.LegacyMetadataTransform;
import net.neoforged.moddevgradle.legacyforge.internal.LegacyMetadataVariants;
import org.gradle.api.artifacts.CacheableRule;
import org.gradle.api.artifacts.ComponentMetadataContext;
import org.gradle.api.artifacts.ComponentMetadataRule;
import org.gradle.api.artifacts.DirectDependenciesMetadata;
import org.gradle.api.model.ObjectFactory;
import org.jetbrains.annotations.ApiStatus;

/** Adds the classifier variants consumed by the shared MCP workflow to Forge's Maven module. */
// Userdev metadata arrives as a param (PlatformMetadataRules): reading it here via RepositoryResourceAccessor would
// re-download the jar whenever the 24h external-resource cache expires, even with the rule result itself cached.
@ApiStatus.Internal
@CacheableRule
public class LegacyForgeMetadataTransform implements ComponentMetadataRule {
    private final ObjectFactory objects;
    private final String expectedVersion;
    private final String userdevConfigJson;

    @Inject
    public LegacyForgeMetadataTransform(ObjectFactory objects, String expectedVersion, String userdevConfigJson) {
        this.objects = objects;
        this.expectedVersion = expectedVersion;
        this.userdevConfigJson = userdevConfigJson;
    }

    @Override
    public void execute(ComponentMetadataContext context) {
        var id = context.getDetails().getId();
        // The metadata was bootstrapped for the pinned platform version only; leave other versions untouched.
        if (!id.getVersion().equals(expectedVersion)) {
            return;
        }

        var versionCapabilities = VersionCapabilitiesInternal.ofForgeVersion(id.getVersion());
        LegacyMetadataVariants.addLegacyForgeVariants(
                context,
                objects,
                new Gson().fromJson(userdevConfigJson, JsonObject.class),
                LegacyForgeArtifacts.userdevJarName(id.getName(), id.getVersion(), versionCapabilities),
                (dependencies, notation) -> addLegacyForgeLibrary(dependencies, id.getVersion(), notation));
        LegacyMetadataTransform.disableImplicitVariants(context, "apiElements", "runtimeElements");
    }

    private static void addLegacyForgeLibrary(
            DirectDependenciesMetadata dependencies, String forgeVersion, String libraryNotation) {
        var normalizedNotation = forgeVersion.startsWith("1.12.2-")
                ? LegacyForgeLibraryMetadataRule.normalizeLibraryNotation(libraryNotation)
                : libraryNotation;
        if (normalizedNotation != null) {
            dependencies.add(normalizedNotation);
        }
    }
}
