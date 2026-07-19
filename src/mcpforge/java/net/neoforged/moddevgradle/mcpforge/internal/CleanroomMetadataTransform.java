package net.neoforged.moddevgradle.mcpforge.internal;

import javax.inject.Inject;
import org.gradle.api.Action;
import org.gradle.api.artifacts.ComponentMetadataContext;
import org.gradle.api.artifacts.ComponentMetadataDetails;
import org.gradle.api.artifacts.DirectDependenciesMetadata;
import org.gradle.api.artifacts.MutableVariantFilesMetadata;
import org.gradle.api.artifacts.repositories.RepositoryResourceAccessor;
import org.gradle.api.attributes.Bundling;
import org.gradle.api.attributes.Category;
import org.gradle.api.attributes.DocsType;
import org.gradle.api.attributes.LibraryElements;
import org.gradle.api.attributes.Usage;
import org.gradle.api.model.ObjectFactory;

/** Adds the classifier variants consumed by the shared MCP workflow to Cleanroom's Maven module. */
// Deliberately not cacheable: Gradle 8.9 cannot restore this rule's repository-resource result from md-rule.bin.
public final class CleanroomMetadataTransform extends LegacyMetadataTransform {
    @Inject
    public CleanroomMetadataTransform(ObjectFactory objects, RepositoryResourceAccessor repositoryResourceAccessor) {
        super(objects, repositoryResourceAccessor);
    }

    @Override
    public void execute(ComponentMetadataContext context) {
        var userdevPath = createPath(context, "userdev", "jar");
        var installerPath = createPath(context, "installer", "jar");
        var userdev = CleanroomMetadata.parseUserdev(readTextFromJar(userdevPath, "config.json"));
        var installer = CleanroomMetadata.parseInstaller(readTextFromJar(installerPath, "version.json"));
        if (installer.libraries().isEmpty()) {
            throw new IllegalStateException("Cleanroom installer contains no libraries: " + installerPath);
        }
        adaptWithMetadata(context, userdev);
    }

    private void adaptWithMetadata(ComponentMetadataContext context, CleanroomMetadata.Userdev userdev) {
        var details = context.getDetails();
        var id = details.getId();
        var userdevJarName = id.getName() + "-" + id.getVersion() + "-userdev.jar";
        var universalJarName = CleanroomMetadata.artifact(userdev.universal())
                .fileNameFor(id.getGroup(), id.getName(), id.getVersion());
        var sourcesJarName = CleanroomMetadata.artifact(userdev.sources())
                .fileNameFor(id.getGroup(), id.getName(), id.getVersion());

        details.addVariant("modDevConfig", variant -> {
            variant.withFiles(files -> files.addFile(userdevJarName, userdevJarName));
            variant.withCapabilities(capabilities -> capabilities.addCapability("net.neoforged", "neoforge-moddev-config", id.getVersion()));
        });

        Action<DirectDependenciesMetadata> runtimeDependencies = dependencies -> {
            for (var library : userdev.libraries()) {
                dependencies.add(library);
            }
        };
        Action<DirectDependenciesMetadata> compileDependencies = dependencies -> {
            runtimeDependencies.execute(dependencies);
            dependencies.add("com.cleanroommc:lwjglx:1.0.0");
        };

        details.addVariant("modDevBundle", variant -> {
            variant.withFiles(files -> files.addFile(userdevJarName, userdevJarName));
            variant.withDependencies(dependencies -> dependencies.add(CleanroomMetadata.artifact(userdev.mcp()).moduleNotation()));
            variant.withCapabilities(capabilities -> capabilities.addCapability("net.neoforged", "neoforge-moddev-bundle", id.getVersion()));
        });

        details.addVariant("modDevModulePath", variant -> {
            variant.withCapabilities(capabilities -> capabilities.addCapability("net.neoforged", "neoforge-moddev-module-path", id.getVersion()));
        });

        addLibraryVariant(details, "modDevApiElements", Usage.JAVA_API, compileDependencies, id.getVersion(), false);
        addLibraryVariant(details, "modDevRuntimeElements", Usage.JAVA_RUNTIME, runtimeDependencies, id.getVersion(), true);

        details.addVariant("universalJar", variant -> {
            variant.attributes(attributes -> {
                attributes.attribute(Category.CATEGORY_ATTRIBUTE, objects.named(Category.class, Category.LIBRARY));
                attributes.attribute(Bundling.BUNDLING_ATTRIBUTE, objects.named(Bundling.class, Bundling.EXTERNAL));
                attributes.attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage.class, Usage.JAVA_RUNTIME));
                attributes.attribute(LibraryElements.LIBRARY_ELEMENTS_ATTRIBUTE, objects.named(LibraryElements.class, LibraryElements.JAR));
            });
            variant.withFiles(files -> files.addFile(universalJarName, universalJarName));
        });

        details.addVariant("sourcesElements", variant -> {
            variant.attributes(attributes -> {
                attributes.attribute(Category.CATEGORY_ATTRIBUTE, objects.named(Category.class, Category.DOCUMENTATION));
                attributes.attribute(DocsType.DOCS_TYPE_ATTRIBUTE, objects.named(DocsType.class, DocsType.SOURCES));
                attributes.attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage.class, Usage.JAVA_RUNTIME));
            });
            variant.withFiles(files -> files.addFile(sourcesJarName, sourcesJarName));
        });

        disableImplicitVariants(context);
    }

    private void addLibraryVariant(
            ComponentMetadataDetails details,
            String name,
            String usage,
            Action<DirectDependenciesMetadata> dependencies,
            String version,
            boolean removeFiles) {
        details.addVariant(name, variant -> {
            variant.attributes(attributes -> {
                attributes.attribute(Category.CATEGORY_ATTRIBUTE, objects.named(Category.class, Category.LIBRARY));
                attributes.attribute(Bundling.BUNDLING_ATTRIBUTE, objects.named(Bundling.class, Bundling.EXTERNAL));
                attributes.attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage.class, usage));
            });
            variant.withCapabilities(capabilities -> {
                capabilities.removeCapability(details.getId().getGroup(), details.getId().getName());
                capabilities.addCapability("net.neoforged", "neoforge-dependencies", version);
            });
            if (removeFiles) {
                variant.withFiles(MutableVariantFilesMetadata::removeAllFiles);
            }
            variant.withDependencies(dependencies);
        });
    }
}
