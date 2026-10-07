package net.neoforged.moddevgradle.legacyforge.internal;

import com.google.gson.JsonObject;
import javax.inject.Inject;
import org.gradle.api.artifacts.CacheableRule;
import org.gradle.api.artifacts.ComponentMetadataContext;
import org.gradle.api.artifacts.DirectDependenciesMetadata;
import org.gradle.api.artifacts.repositories.RepositoryResourceAccessor;
import org.gradle.api.model.ObjectFactory;

@CacheableRule
class LegacyForgeMetadataTransform extends LegacyMetadataTransform {
    @Inject
    public LegacyForgeMetadataTransform(ObjectFactory objects, RepositoryResourceAccessor repositoryResourceAccessor) {
        super(objects, repositoryResourceAccessor);
    }

    @Override
    public void execute(ComponentMetadataContext context) {
        executeWithConfig(context, createPath(context, "userdev", "jar"));
    }

    @Override
    public void adaptWithConfig(ComponentMetadataContext context, JsonObject config) {
        var id = context.getDetails().getId();

        LegacyMetadataVariants.addLegacyForgeVariants(
                context,
                objects,
                config,
                id.getName() + "-" + id.getVersion() + "-userdev.jar",
                DirectDependenciesMetadata::add);
    }
}
