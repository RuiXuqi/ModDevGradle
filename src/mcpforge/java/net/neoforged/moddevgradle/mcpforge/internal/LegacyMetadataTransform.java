package net.neoforged.moddevgradle.mcpforge.internal;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import java.io.BufferedInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.jar.JarInputStream;
import org.gradle.api.GradleException;
import org.gradle.api.artifacts.ComponentMetadataContext;
import org.gradle.api.artifacts.ComponentMetadataRule;
import org.gradle.api.artifacts.repositories.RepositoryResourceAccessor;
import org.gradle.api.model.ObjectFactory;

public abstract class LegacyMetadataTransform implements ComponentMetadataRule {
    protected final ObjectFactory objects;
    private final RepositoryResourceAccessor repositoryResourceAccessor;

    LegacyMetadataTransform(ObjectFactory objects, RepositoryResourceAccessor repositoryResourceAccessor) {
        this.objects = objects;
        this.repositoryResourceAccessor = repositoryResourceAccessor;
    }

    protected final void executeWithConfig(
            ComponentMetadataContext context,
            String path,
            BiConsumer<ComponentMetadataContext, JsonObject> adapter) {
        adapter.accept(context, readJsonFromJar(path, "config.json", JsonObject.class));
        disableImplicitVariants(context);
    }

    protected final <T> T readJsonFromJar(String path, String entryName, Class<T> type) {
        return new Gson().fromJson(readTextFromJar(path, entryName), type);
    }

    protected final String readTextFromJar(String path, String entryName) {
        var result = new String[1];
        repositoryResourceAccessor.withResource(path, inputStream -> {
            try (var zin = new JarInputStream(new BufferedInputStream(inputStream))) {
                for (var entry = zin.getNextJarEntry(); entry != null; entry = zin.getNextJarEntry()) {
                    if (entry.getName().equals(entryName)) {
                        var json = new String(zin.readAllBytes(), StandardCharsets.UTF_8);
                        result[0] = json;
                        return;
                    }
                }
            } catch (IOException e) {
                throw new GradleException("Failed to read " + entryName + " from " + path, e);
            }
        });

        if (result[0] == null) {
            throw new GradleException("Couldn't find " + entryName + " in " + path);
        }
        return result[0];
    }

    protected final void disableImplicitVariants(ComponentMetadataContext context) {

        // Use a fake capability to make it impossible for the implicit variants to be selected
        for (var implicitVariantName : List.of("compile", "runtime", "apiElements", "runtimeElements")) {
            var details = context.getDetails();
            details.withVariant(implicitVariantName, variant -> {
                variant.withCapabilities(caps -> {
                    caps.removeCapability(details.getId().getGroup(), details.getId().getName());
                    caps.addCapability("___dummy___", "___dummy___", "___dummy___");
                });
            });
        }
    }

    protected final String createPath(ComponentMetadataContext context, String classifier, String extension) {
        var id = context.getDetails().getId();
        return id.getGroup().replace('.', '/') + "/" + id.getName() + "/" + id.getVersion() + "/" + (id.getName() + "-" + id.getVersion() + (classifier.isBlank() ? "" : "-" + classifier) + "." + extension);
    }
}
