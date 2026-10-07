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
import org.jetbrains.annotations.ApiStatus;

/** Exposes legacy launcher-native classifiers as extractable Gradle variants. */
@CacheableRule
@ApiStatus.Internal
public final class CleanroomNativeMetadataRule implements ComponentMetadataRule {
    static final Attribute<String> CLASSIFIER_ATTRIBUTE = Attribute.of("net.neoforged.moddevgradle.cleanroom.native.classifier", String.class);
    static final String NATIVE_USAGE = "cleanroom-native";
    /**
     * The only module in Cleanroom's installer profile whose native jar has to be extracted to disk: MCP-era launchers
     * load natives from a directory next to the game directory instead of off the classpath.
     */
    static final List<String> MODULES = List.of("com.mojang:text2speech");
    /**
     * Every classifier spelling that can appear in a launcher {@code natives} map for {@link #MODULES}. Gradle
     * resolves through a declared variant per classifier, and {@code NativePlatform.mappedNativeClassifier} hands
     * the metadata value on verbatim rather than normalizing it, so a spelling missing from this list becomes an
     * unresolvable dependency instead of falling back to something close enough.
     */
    private static final List<String> CLASSIFIERS = List.of(
            // The plain launcher spellings used by the 1.12.2-era metadata this fork reads.
            "natives-windows",
            // ${arch} expansion: Architecture.launcherArch is "64", so a "natives-windows-${arch}" entry resolves
            // to this (pinned by expandsArchitecturePlaceholderInMappedNativeClassifier).
            "natives-windows-64",
            "natives-linux",
            "natives-linux-64",
            "natives-osx",
            "natives-osx-64",
            // Cleanroom's metadata pairs the launcher rule key "osx" with the LWJGL 3 spelling of macOS, and the
            // value is used as-is (pinned by selectsMacosNativeClassifierWithoutNormalizingInstallerValue).
            "natives-macos",
            // The Apple Silicon spelling of the same module; the installer metadata singles Apple Silicon out
            // with "osx-arm64" rules, which NativePlatform.matches decodes into the ARM64 architecture.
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
