package net.neoforged.moddevgradle.mcpforge.internal;

import java.util.LinkedHashMap;
import java.util.Map;
import net.neoforged.moddevgradle.internal.ModdingDependencies;
import net.neoforged.moddevgradle.internal.UserDevConfig;
import net.neoforged.moddevgradle.mcpforge.dsl.McpForgeExtension;
import org.gradle.api.InvalidUserCodeException;
import org.gradle.api.Project;
import org.gradle.api.file.FileCollection;
import org.gradle.api.file.RegularFile;
import org.gradle.api.provider.Provider;

/**
 * The run environment a Cleanroom-style userdev config supplies itself, through the run templates in its metadata.
 * Applies the template environment variables to every run, substituting the placeholders that ForgeGradle historically
 * provided and whose values are already known while the runs are being configured ({@code {natives}},
 * {@code {mcp_to_srg}} and {@code {mcp_mappings}}).
 * {@code {asset_index}} and {@code {assets_root}} are passed on verbatim, since they can only be resolved from a file
 * that NFRT writes while the build is executing; the consumers of the run environment resolve them.
 */
final class UserDevRunEnvironment {
    private UserDevRunEnvironment() {}

    static void configure(
            Project project,
            McpForgeExtension extension,
            ModdingDependencies dependencies,
            Provider<RegularFile> intermediateToNamedTsrg,
            Provider<RegularFile> mappingsCsv) {
        var runTypesConfigDependency = dependencies.runTypesConfigDependency();
        var runTemplatesConfig = project.getConfigurations().create("mcpForgeRunTemplatesConfigOnly", spec -> {
            spec.setDescription("Resolves exclusively the userdev JSON for computing run environment variables");
            spec.setCanBeResolved(true);
            spec.setCanBeConsumed(false);
            spec.setTransitive(false);
            if (runTypesConfigDependency != null) {
                spec.getDependencies().add(runTypesConfigDependency.copy());
            }
        });
        var runTemplates = project.files(runTemplatesConfig);

        extension.getRuns().configureEach(run -> {
            // Capture providers only. This value reaches a task input, and the run model cannot be serialized into the
            // configuration cache, because it holds on to a Configuration.
            var runType = run.getType();
            var nativesDirectory = run.getGameDirectory().map(dir -> dir.dir("natives").getAsFile().getAbsolutePath());
            run.getEnvironment().putAll(project.getProviders().provider(() -> environmentOf(
                    runTemplates,
                    runType.get(),
                    nativesDirectory.get(),
                    intermediateToNamedTsrg.get().getAsFile().getAbsolutePath(),
                    mappingsCsv.get().getAsFile().getAbsolutePath())));
        });
    }

    private static Map<String, String> environmentOf(
            FileCollection runTemplates,
            String runType,
            String nativesDirectory,
            String intermediateToNamedTsrg,
            String mappingsCsv) {
        var config = UserDevConfig.from(runTemplates.getSingleFile());
        var template = config.runs().get(runType);
        if (template == null) {
            throw new InvalidUserCodeException("Run type '" + runType + "' is not present in the userdev config");
        }

        var placeholders = new LinkedHashMap<String, String>();
        placeholders.put("{natives}", nativesDirectory);
        placeholders.put("{mcp_to_srg}", intermediateToNamedTsrg);
        placeholders.put("{mcp_mappings}", mappingsCsv);

        var environment = new LinkedHashMap<>(template.env());
        environment.replaceAll((key, value) -> {
            for (var placeholder : placeholders.entrySet()) {
                value = value.replace(placeholder.getKey(), placeholder.getValue());
            }
            return value;
        });
        return environment;
    }
}
