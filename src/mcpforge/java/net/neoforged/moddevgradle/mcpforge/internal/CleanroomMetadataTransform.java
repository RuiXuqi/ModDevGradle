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
    static final String CAPABILITY_GROUP = "net.neoforged";
    static final String NATIVES_CAPABILITY = "neoforge-dependencies-natives";

    private final NativePlatform platform;
    private final int expectedUserdevSpec;

    @Inject
    public CleanroomMetadataTransform(
            ObjectFactory objects,
            RepositoryResourceAccessor repositoryResourceAccessor,
            String operatingSystem,
            String architecture,
            int expectedUserdevSpec) {
        super(objects, repositoryResourceAccessor);
        platform = NativePlatform.from(operatingSystem, architecture);
        this.expectedUserdevSpec = expectedUserdevSpec;
    }

    @Override
    public void execute(ComponentMetadataContext context) {
        var userdevPath = createPath(context, "userdev", "jar");
        var installerPath = createPath(context, "installer", "jar");
        var userdev = CleanroomMetadata.parseUserdev(readTextFromJar(userdevPath, "config.json"));
        if (userdev.spec() != expectedUserdevSpec) {
            throw new IllegalStateException("Cleanroom userdev spec " + userdev.spec()
                    + " does not match the resolved platform profile spec " + expectedUserdevSpec);
        }
        var installer = CleanroomMetadata.parseInstaller(readTextFromJar(installerPath, "version.json"));
        if (installer.libraries().isEmpty()) {
            throw new IllegalStateException("Cleanroom installer contains no libraries: " + installerPath);
        }
        adaptWithMetadata(context, userdev, installer);
    }

    private void adaptWithMetadata(
            ComponentMetadataContext context,
            CleanroomMetadata.Userdev userdev,
            CleanroomMetadata.Installer installer) {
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

        var runtimeSelection = CleanroomRuntimeLibrarySelector.selectRuntime(userdev, installer, platform);
        Action<DirectDependenciesMetadata> runtimeDependencies = dependencies -> addSelectedLibraries(dependencies, runtimeSelection, true);
        Action<DirectDependenciesMetadata> compileDependencies = dependencies -> {
            addSelectedLibraries(dependencies, runtimeSelection, false);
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
        addNativeLibrariesVariant(details, runtimeSelection, id.getVersion());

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

    private static void addLwjglDependency(
            DirectDependenciesMetadata dependencies,
            CleanroomRuntimeLibrarySelector.NativeDependency library,
            boolean includeNative) {
        var variantName = CleanroomLwjglMetadataRule.variantName(
                library.baseClassifier(), includeNative ? library.classifier() : null);
        dependencies.add(library.baseNotation(), dependency -> dependency.attributes(
                attributes -> attributes.attribute(CleanroomLwjglMetadataRule.VARIANT_ATTRIBUTE, variantName)));
    }

    private static void addSelectedLibraries(
            DirectDependenciesMetadata dependencies,
            CleanroomRuntimeLibrarySelector.RuntimeSelection selection,
            boolean includeNatives) {
        for (var library : selection.normalLibraries()) {
            dependencies.add(library);
        }
        for (var nativeLibrary : selection.nativeLibraries()) {
            addLwjglDependency(dependencies, nativeLibrary, includeNatives);
        }
    }

    private void addNativeLibrariesVariant(
            ComponentMetadataDetails details,
            CleanroomRuntimeLibrarySelector.RuntimeSelection selection,
            String version) {
        details.addVariant("modDevNativeLibraries", variant -> {
            variant.attributes(attributes -> {
                attributes.attribute(Category.CATEGORY_ATTRIBUTE, objects.named(Category.class, Category.LIBRARY));
                attributes.attribute(Bundling.BUNDLING_ATTRIBUTE, objects.named(Bundling.class, Bundling.EXTERNAL));
                attributes.attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage.class, Usage.JAVA_RUNTIME));
                attributes.attribute(
                        LibraryElements.LIBRARY_ELEMENTS_ATTRIBUTE,
                        objects.named(LibraryElements.class, LibraryElements.JAR));
            });
            variant.withCapabilities(capabilities -> {
                capabilities.removeCapability(details.getId().getGroup(), details.getId().getName());
                capabilities.addCapability(CAPABILITY_GROUP, NATIVES_CAPABILITY, version);
            });
            variant.withFiles(MutableVariantFilesMetadata::removeAllFiles);
            variant.withDependencies(dependencies -> {
                for (var nativeLibrary : selection.extractedNativeLibraries()) {
                    dependencies.add(nativeLibrary.baseNotation(), dependency -> dependency.attributes(
                            attributes -> {
                                attributes.attribute(
                                        Usage.USAGE_ATTRIBUTE,
                                        objects.named(Usage.class, CleanroomNativeMetadataRule.NATIVE_USAGE));
                                attributes.attribute(
                                        CleanroomNativeMetadataRule.CLASSIFIER_ATTRIBUTE,
                                        nativeLibrary.classifier());
                            }));
                }
            });
        });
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
