package net.neoforged.moddevgradle.mcpforge.internal;

import java.util.List;
import javax.inject.Inject;
import org.gradle.api.artifacts.CacheableRule;
import org.gradle.api.artifacts.ComponentMetadataContext;
import org.gradle.api.artifacts.ComponentMetadataRule;
import org.gradle.api.attributes.Attribute;
import org.gradle.api.attributes.Bundling;
import org.gradle.api.attributes.Category;
import org.gradle.api.attributes.LibraryElements;
import org.gradle.api.attributes.Usage;
import org.gradle.api.model.ObjectFactory;

/** Exposes legacy launcher-native classifiers as extractable Gradle variants. */
@CacheableRule
public final class CleanroomNativeMetadataRule implements ComponentMetadataRule {
    static final Attribute<String> CLASSIFIER_ATTRIBUTE = Attribute.of("net.neoforged.moddevgradle.cleanroom.native.classifier", String.class);
    static final String NATIVE_USAGE = "cleanroom-native";
    static final List<String> MODULES = List.of("com.mojang:text2speech");
    private static final List<String> CLASSIFIERS = List.of(
            "natives-windows",
            "natives-windows-64",
            "natives-linux",
            "natives-linux-64",
            "natives-osx",
            "natives-osx-64",
            "natives-macos",
            "natives-macos-arm64");

    private final ObjectFactory objects;

    @Inject
    public CleanroomNativeMetadataRule(ObjectFactory objects) {
        this.objects = objects;
    }

    @Override
    public void execute(ComponentMetadataContext context) {
        var details = context.getDetails();
        var id = details.getId();
        for (var classifier : CLASSIFIERS) {
            details.addVariant("cleanroomNative-" + classifier, variant -> {
                variant.attributes(attributes -> {
                    attributes.attribute(Category.CATEGORY_ATTRIBUTE, objects.named(Category.class, Category.LIBRARY));
                    attributes.attribute(Bundling.BUNDLING_ATTRIBUTE, objects.named(Bundling.class, Bundling.EXTERNAL));
                    attributes.attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage.class, NATIVE_USAGE));
                    attributes.attribute(
                            LibraryElements.LIBRARY_ELEMENTS_ATTRIBUTE,
                            objects.named(LibraryElements.class, LibraryElements.JAR));
                    attributes.attribute(CLASSIFIER_ATTRIBUTE, classifier);
                });
                variant.withFiles(files -> files.addFile(
                        id.getName() + "-" + id.getVersion() + "-" + classifier + ".jar"));
            });
        }
    }

    static boolean supports(CleanroomMetadata.Artifact artifact) {
        return MODULES.contains(artifact.group() + ":" + artifact.name());
    }
}
