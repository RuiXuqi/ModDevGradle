package net.neoforged.moddevgradle.legacyforge.internal;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import java.io.BufferedInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.jar.JarInputStream;
import org.gradle.api.GradleException;
import org.gradle.api.artifacts.ComponentMetadataContext;
import org.gradle.api.artifacts.ComponentMetadataRule;
import org.gradle.api.artifacts.repositories.RepositoryResourceAccessor;
import org.gradle.api.model.ObjectFactory;
import org.jetbrains.annotations.ApiStatus;

@ApiStatus.Internal
public abstract class LegacyMetadataTransform implements ComponentMetadataRule {
    /** The variants Gradle synthesizes from a POM when a module publishes no Gradle module metadata. */
    private static final List<String> POM_DERIVED_VARIANTS = List.of("compile", "runtime");

    protected final ObjectFactory objects;
    private final RepositoryResourceAccessor repositoryResourceAccessor;

    LegacyMetadataTransform(ObjectFactory objects, RepositoryResourceAccessor repositoryResourceAccessor) {
        this.objects = objects;
        this.repositoryResourceAccessor = repositoryResourceAccessor;
    }

    protected final void executeWithConfig(ComponentMetadataContext context, String path) {
        JsonObject[] configRootHolder = new JsonObject[1];
        repositoryResourceAccessor.withResource(path, inputStream -> {
            try (var zin = new JarInputStream(new BufferedInputStream(inputStream))) {
                for (var entry = zin.getNextJarEntry(); entry != null; entry = zin.getNextJarEntry()) {
                    if (entry.getName().equals("config.json")) {
                        var configJson = new String(zin.readAllBytes(), StandardCharsets.UTF_8);
                        configRootHolder[0] = new Gson().fromJson(configJson, JsonObject.class);
                    }
                }
            } catch (IOException e) {
                throw new GradleException("Failed to read " + path);
            }
        });

        if (configRootHolder[0] == null) {
            throw new GradleException("Couldn't find config.json in " + path);
        }
        adaptWithConfig(context, configRootHolder[0]);

        disableImplicitVariants(context);
    }

    /**
     * Prevents Gradle from selecting the variants a module exposes on its own, so that only the variants declared by
     * our metadata rules remain selectable. Implemented by moving them onto a capability nothing ever requests.
     *
     * @param additionalVariantNames Variants to disable on top of the POM-derived ones, for modules that publish
     *                               their own Gradle module metadata.
     */
    public static void disableImplicitVariants(ComponentMetadataContext context, String... additionalVariantNames) {
        var variantNames = new ArrayList<>(POM_DERIVED_VARIANTS);
        variantNames.addAll(List.of(additionalVariantNames));

        // Use a fake capability to make it impossible for the implicit variants to be selected
        for (var implicitVariantName : variantNames) {
            var details = context.getDetails();
            details.withVariant(implicitVariantName, variant -> {
                variant.withCapabilities(caps -> {
                    caps.removeCapability(details.getId().getGroup(), details.getId().getName());
                    caps.addCapability("___dummy___", "___dummy___", "___dummy___");
                });
            });
        }
    }

    protected abstract void adaptWithConfig(ComponentMetadataContext context, JsonObject config);

    protected final String createPath(ComponentMetadataContext context, String classifier, String extension) {
        var id = context.getDetails().getId();
        return id.getGroup().replace('.', '/') + "/" + id.getName() + "/" + id.getVersion() + "/" + (id.getName() + "-" + id.getVersion() + (classifier.isBlank() ? "" : "-" + classifier) + "." + extension);
    }
}
