package net.neoforged.moddevgradle.legacyforge.internal;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.function.BiConsumer;
import org.gradle.api.Action;
import org.gradle.api.artifacts.ComponentMetadataContext;
import org.gradle.api.artifacts.DirectDependenciesMetadata;
import org.gradle.api.artifacts.MutableVariantFilesMetadata;
import org.gradle.api.attributes.Bundling;
import org.gradle.api.attributes.Category;
import org.gradle.api.attributes.LibraryElements;
import org.gradle.api.attributes.Usage;
import org.gradle.api.attributes.java.TargetJvmVersion;
import org.gradle.api.model.ObjectFactory;
import org.jetbrains.annotations.ApiStatus;

/**
 * The variants that the ModDev workflow expects on legacy Forge and MCP modules, which publish either no Gradle
 * module metadata at all or metadata that predates this workflow.
 */
@ApiStatus.Internal
public final class LegacyMetadataVariants {
    private LegacyMetadataVariants() {}

    /**
     * @param config         The {@code config.json} of the platform's userdev artifact.
     * @param userdevJarName Name of the userdev artifact to attach, whose classifier depends on the Forge version.
     * @param libraryAdder   Declares a single library from the userdev config, so that platforms can rewrite or drop
     *                       notations which are not resolvable as published.
     */
    public static void addLegacyForgeVariants(
            ComponentMetadataContext context,
            ObjectFactory objects,
            JsonObject config,
            String userdevJarName,
            BiConsumer<DirectDependenciesMetadata, String> libraryAdder) {
        var details = context.getDetails();
        var id = details.getId();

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
                    libraryAdder.accept(dependencies, library.getAsString());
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
                    libraryAdder.accept(dependencies, library.getAsString());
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

    /**
     * @param config The {@code config.json} of the MCP data zip.
     */
    public static void addMcpVariants(ComponentMetadataContext context, ObjectFactory objects, JsonObject config) {
        var details = context.getDetails();
        var id = details.getId();

        var zipDataName = id.getName() + "-" + id.getVersion() + ".zip";

        // Very old versions did not specify this. Default to 8 in those cases.
        var javaTarget = config.has("java_target")
                ? config.getAsJsonPrimitive("java_target").getAsInt()
                : 8;

        // a.k.a. "neoformData"
        // Primarily pulled to use for NFRT manifest
        details.addVariant("mcpData", variantMetadata -> {
            variantMetadata.withFiles(files -> files.addFile(zipDataName));
            variantMetadata.attributes(attributes -> {
                attributes.attribute(TargetJvmVersion.TARGET_JVM_VERSION_ATTRIBUTE, javaTarget);
            });
            // Add tools required by this version of MCP as dependencies of this variant
            variantMetadata.withDependencies(dependencies -> {
                var functions = config.getAsJsonObject("functions");
                for (var function : functions.entrySet()) {
                    var toolCoordinate = ((JsonObject) function.getValue()).getAsJsonPrimitive("version").getAsString();
                    dependencies.add(toolCoordinate);
                }
            });
            variantMetadata.withCapabilities(capabilities -> {
                capabilities.addCapability("net.neoforged", "neoform", id.getVersion());
            });
        });

        addDependenciesVariant(context, objects, "mcpRuntimeElements", javaTarget, Usage.JAVA_RUNTIME, deps -> {});

        addDependenciesVariant(context, objects, "mcpApiElements", javaTarget, Usage.JAVA_API, dependencies -> {
            var libraries = config.getAsJsonObject("libraries").getAsJsonArray("joined");
            for (JsonElement library : libraries) {
                dependencies.add(library.getAsString());
            }
        });
    }

    private static void addDependenciesVariant(ComponentMetadataContext context, ObjectFactory objects, String name, int javaTarget, String usage, Action<DirectDependenciesMetadata> deps) {
        context.getDetails().addVariant(name, variantMetadata -> {
            variantMetadata.attributes(attributes -> {
                attributes.attribute(TargetJvmVersion.TARGET_JVM_VERSION_ATTRIBUTE, javaTarget);
                attributes.attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage.class, usage));
            });
            variantMetadata.withDependencies(dependencies -> {
                deps.execute(dependencies);
                dependencies.add("net.neoforged:minecraft-dependencies:" + context.getDetails().getId().getVersion());
            });
            variantMetadata.withCapabilities(capabilities -> {
                capabilities.addCapability("net.neoforged", "neoform-dependencies", context.getDetails().getId().getVersion());
            });
        });
    }
}
