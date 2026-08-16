package net.neoforged.moddevgradle.mcpforge.internal;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import javax.inject.Inject;
import net.neoforged.moddevgradle.internal.utils.VersionCapabilitiesInternal;
import org.gradle.api.Action;
import org.gradle.api.artifacts.CacheableRule;
import org.gradle.api.artifacts.ComponentMetadataContext;
import org.gradle.api.artifacts.ComponentMetadataRule;
import org.gradle.api.artifacts.DirectDependenciesMetadata;
import org.gradle.api.artifacts.MutableVariantFilesMetadata;
import org.gradle.api.attributes.Bundling;
import org.gradle.api.attributes.Category;
import org.gradle.api.attributes.LibraryElements;
import org.gradle.api.attributes.Usage;
import org.gradle.api.model.ObjectFactory;

/** Adds the classifier variants consumed by the shared MCP workflow to Forge's Maven module. */
// Userdev metadata arrives as a param (MetadataBootstrap): reading it here via RepositoryResourceAccessor would
// re-download the jar whenever the 24h external-resource cache expires, even with the rule result itself cached.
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
        // The metadata was bootstrapped for the pinned platform version only; leave other versions untouched.
        if (!context.getDetails().getId().getVersion().equals(expectedVersion)) {
            return;
        }
        adaptWithConfig(context, new Gson().fromJson(userdevConfigJson, JsonObject.class));
        LegacyMetadataTransform.disableImplicitVariants(context);
    }

    private void adaptWithConfig(ComponentMetadataContext context, JsonObject config) {
        var details = context.getDetails();
        var id = details.getId();
        var versionCapabilities = VersionCapabilitiesInternal.ofForgeVersion(id.getVersion());

        var userdevJarName = LegacyForgeArtifacts.userdevJarName(id.getName(), id.getVersion(), versionCapabilities);
        var universalJarName = id.getName() + "-" + id.getVersion() + "-universal.jar";

        Action<DirectDependenciesMetadata> vanillaDependencies = deps -> {
            deps.add("de.oceanlabs.mcp:mcp_config:" + id.getVersion().split("-")[0]);
            deps.add("net.neoforged:minecraft-dependencies:" + id.getVersion().split("-")[0]);
        };

        details.addVariant("modDevConfig", variantMetadata -> {
            variantMetadata.withFiles(metadata -> metadata.addFile(userdevJarName, userdevJarName));
            variantMetadata.withCapabilities(capabilities -> {
                capabilities.addCapability("net.neoforged", "neoforge-moddev-config", id.getVersion());
            });
        });
        details.addVariant("modDevBundle", variantMetadata -> {
            variantMetadata.withFiles(metadata -> metadata.addFile(userdevJarName, userdevJarName));
            variantMetadata.withDependencies(vanillaDependencies);
            variantMetadata.withCapabilities(capabilities -> {
                capabilities.addCapability("net.neoforged", "neoforge-moddev-bundle", id.getVersion());
            });
        });
        details.addVariant("modDevModulePath", variantMetadata -> {
            variantMetadata.withDependencies(dependencies -> {
                // Support versions that do not declare modules
                if (config.has("modules")) {
                    var modules = config.getAsJsonArray("modules");
                    for (JsonElement module : modules) {
                        dependencies.add(module.getAsString());
                    }
                }
            });
            variantMetadata.withCapabilities(capabilities -> {
                capabilities.addCapability("net.neoforged", "neoforge-moddev-module-path", id.getVersion());
            });
        });
        details.addVariant("modDevApiElements", variantMetadata -> {
            variantMetadata.attributes(attributes -> {
                attributes.attribute(Category.CATEGORY_ATTRIBUTE, objects.named(Category.class, Category.LIBRARY));
                attributes.attribute(Bundling.BUNDLING_ATTRIBUTE, objects.named(Bundling.class, Bundling.EXTERNAL));
                attributes.attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage.class, Usage.JAVA_API));
            });
            variantMetadata.withDependencies(dependencies -> {
                var libraries = config.getAsJsonArray("libraries");
                for (JsonElement library : libraries) {
                    addLegacyForgeLibrary(dependencies, id.getVersion(), library.getAsString());
                }
            });
            variantMetadata.withDependencies(vanillaDependencies);
            variantMetadata.withCapabilities(capabilities -> {
                capabilities.addCapability("net.neoforged", "neoforge-dependencies", id.getVersion());
            });
        });
        details.addVariant("modDevRuntimeElements", variantMetadata -> {
            variantMetadata.attributes(attributes -> {
                attributes.attribute(Category.CATEGORY_ATTRIBUTE, objects.named(Category.class, Category.LIBRARY));
                attributes.attribute(Bundling.BUNDLING_ATTRIBUTE, objects.named(Bundling.class, Bundling.EXTERNAL));
                attributes.attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage.class, Usage.JAVA_RUNTIME));
            });
            variantMetadata.withCapabilities(capabilities -> {
                capabilities.removeCapability(id.getGroup(), id.getName());
                capabilities.addCapability("net.neoforged", "neoforge-dependencies", id.getVersion());
            });
            variantMetadata.withDependencies(vanillaDependencies);
            variantMetadata.withFiles(MutableVariantFilesMetadata::removeAllFiles);
            variantMetadata.withDependencies(dependencies -> {
                // Support versions that do not declare modules
                if (config.has("modules")) {
                    var modules = config.getAsJsonArray("modules");
                    for (JsonElement module : modules) {
                        dependencies.add(module.getAsString());
                    }
                }
                var libraries = config.getAsJsonArray("libraries");
                for (JsonElement library : libraries) {
                    addLegacyForgeLibrary(dependencies, id.getVersion(), library.getAsString());
                }
            });
        });

        details.addVariant("universalJar", variantMetadata -> {
            variantMetadata.attributes(attributes -> {
                attributes.attribute(Category.CATEGORY_ATTRIBUTE, objects.named(Category.class, Category.LIBRARY));
                attributes.attribute(Bundling.BUNDLING_ATTRIBUTE, objects.named(Bundling.class, Bundling.EXTERNAL));
                attributes.attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage.class, Usage.JAVA_RUNTIME));
                attributes.attribute(LibraryElements.LIBRARY_ELEMENTS_ATTRIBUTE, objects.named(LibraryElements.class, LibraryElements.JAR));
            });
            variantMetadata.withFiles(metadata -> metadata.addFile(universalJarName, universalJarName));
        });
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
