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
import org.jetbrains.annotations.Nullable;

/** Exposes Cleanroom's LWJGL base jar and selected native as Gradle variants. */
@CacheableRule
@ApiStatus.Internal
public final class CleanroomLwjglMetadataRule implements ComponentMetadataRule {
    static final Attribute<String> VARIANT_ATTRIBUTE = Attribute.of("net.neoforged.moddevgradle.cleanroom.lwjgl.variant", String.class);
    /**
     * The LWJGL 3 modules Cleanroom ships, each of which needs its own base jar plus exactly one native jar.
     */
    static final List<String> MODULE_NAMES = List.of(
            "lwjgl",
            "lwjgl-glfw",
            "lwjgl-jemalloc",
            "lwjgl-openal",
            "lwjgl-opengl",
            "lwjgl-stb",
            "lwjgl-tinyfd");

    private final ObjectFactory objects;
    private final String nativeClassifier;

    @Inject
    public CleanroomLwjglMetadataRule(ObjectFactory objects, String nativeClassifier) {
        this.objects = objects;
        this.nativeClassifier = nativeClassifier;
    }

    @Override
    public void execute(ComponentMetadataContext context) {
        addVariant(context, "cleanroomApi", Usage.JAVA_API, null, null);
        addVariant(context, "cleanroomUnsafeApi", Usage.JAVA_API, "unsafe", null);
        addVariant(context, "cleanroomRuntime", Usage.JAVA_RUNTIME, null, nativeClassifier);
        addVariant(context, "cleanroomUnsafeRuntime", Usage.JAVA_RUNTIME, "unsafe", nativeClassifier);
    }

    private void addVariant(
            ComponentMetadataContext context,
            String name,
            String usage,
            @Nullable String baseClassifier,
            @Nullable String selectedNativeClassifier) {
        var details = context.getDetails();
        var id = details.getId();
        details.addVariant(name, variant -> {
            variant.attributes(attributes -> {
                attributes.attribute(Category.CATEGORY_ATTRIBUTE, objects.named(Category.class, Category.LIBRARY));
                attributes.attribute(Bundling.BUNDLING_ATTRIBUTE, objects.named(Bundling.class, Bundling.EXTERNAL));
                attributes.attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage.class, usage));
                attributes.attribute(
                        LibraryElements.LIBRARY_ELEMENTS_ATTRIBUTE,
                        objects.named(LibraryElements.class, LibraryElements.JAR));
                attributes.attribute(
                        VARIANT_ATTRIBUTE,
                        variantName(baseClassifier, selectedNativeClassifier));
            });
            variant.withFiles(files -> {
                files.addFile(fileName(id.getName(), id.getVersion(), baseClassifier));
                if (selectedNativeClassifier != null) {
                    files.addFile(fileName(id.getName(), id.getVersion(), selectedNativeClassifier));
                }
            });
        });
    }

    static String variantName(@Nullable String baseClassifier, @Nullable String nativeClassifier) {
        var base = baseClassifier == null ? "main" : baseClassifier;
        return nativeClassifier == null ? base : base + "+" + nativeClassifier;
    }

    private static String fileName(String module, String version, @Nullable String classifier) {
        return module + "-" + version + (classifier == null ? "" : "-" + classifier) + ".jar";
    }
}
