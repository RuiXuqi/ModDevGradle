package net.neoforged.moddevgradle.mcpforge.internal;

import java.util.ArrayList;
import java.util.Map;
import org.gradle.api.artifacts.CacheableRule;
import org.gradle.api.artifacts.ComponentMetadataContext;
import org.gradle.api.artifacts.ComponentMetadataRule;
import org.gradle.api.artifacts.DirectDependencyMetadata;
import org.jetbrains.annotations.ApiStatus;

/**
 * Normalizes old Forge library metadata that predates today's Maven Central coordinates or only
 * exists as jar-only artifacts on Forge's Maven. Applies to all 1.12.2 Forge versions (2847+).
 */
@ApiStatus.Internal
@CacheableRule
public class LegacyForgeLibraryMetadataRule implements ComponentMetadataRule {
    private static final String SCALA_PLUGINS_GROUP = "org.scala-lang.plugins";
    private static final String SCALA_ACTORS_MIGRATION = "org.scala-lang:scala-actors-migration_2.11";
    private static final Map<String, String> MOVED_LIBRARY_NOTATIONS = Map.of(
            "org.scala-lang:scala-parser-combinators_2.11:1.0.1",
            "org.scala-lang.modules:scala-parser-combinators_2.11:1.0.1",
            "org.scala-lang:scala-swing_2.11:1.0.1",
            "org.scala-lang.modules:scala-swing_2.11:1.0.1",
            "org.scala-lang:scala-xml_2.11:1.0.2",
            "org.scala-lang.modules:scala-xml_2.11:1.0.2");

    @Override
    public void execute(ComponentMetadataContext context) {
        var id = context.getDetails().getId();
        if (!id.getVersion().startsWith("1.12.2-")) {
            return;
        }

        context.getDetails().allVariants(variant -> variant.withDependencies(dependencies -> {
            var toRemove = new ArrayList<DirectDependencyMetadata>();
            var toAdd = new ArrayList<String>();
            for (var dependency : dependencies) {
                var notation = dependency.getGroup() + ":" + dependency.getName() + ":"
                        + dependency.getVersionConstraint().getRequiredVersion();
                var normalizedNotation = normalizeLibraryNotation(notation);
                if (normalizedNotation == null) {
                    toRemove.add(dependency);
                } else if (!normalizedNotation.equals(notation)) {
                    toRemove.add(dependency);
                    toAdd.add(normalizedNotation);
                }
            }
            dependencies.removeAll(toRemove);
            toAdd.forEach(dependencies::add);
        }));
    }

    /**
     * Returns a Maven Central-compatible form of a Forge 1.12.2 userdev library, or {@code null} when
     * the library was only published as an obsolete Forge-side artifact and must not be resolved.
     */
    static String normalizeLibraryNotation(String notation) {
        if (notation.startsWith(SCALA_PLUGINS_GROUP + ":")
                || notation.startsWith(SCALA_ACTORS_MIGRATION + ":")) {
            return null;
        }
        return MOVED_LIBRARY_NOTATIONS.getOrDefault(notation, notation);
    }
}
