package net.neoforged.moddevgradle.mcpforge.internal;

import java.util.List;
import org.gradle.api.artifacts.ComponentMetadataContext;

/** Shared helpers for the metadata rules that graft ModDev variants onto legacy platform modules. */
final class LegacyMetadataTransform {
    private LegacyMetadataTransform() {}

    static void disableImplicitVariants(ComponentMetadataContext context) {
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
}
