package net.neoforged.moddevgradle.mcpforge.internal;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Properties;
import net.neoforged.moddevgradle.dsl.InternalModelHelper;
import net.neoforged.moddevgradle.mcpforge.dsl.McpForgeExtension;
import org.gradle.api.Project;

/**
 * The legacy Forge splash screen, which crashes the 1.12.2 client on macOS. Writes {@code config/splash.properties}
 * with {@code enabled=false} into the game directory when preparing client-like runs, preserving other properties.
 */
final class LegacyForgeSplashScreen {
    private LegacyForgeSplashScreen() {}

    static void disableForClientRuns(Project project, McpForgeExtension extension) {
        extension.getRuns().configureEach(run -> {
            // Capture only providers; the task action must not access the Project or the run model itself.
            var runType = run.getType();
            var gameDirectory = run.getGameDirectory();
            project.getTasks().named(InternalModelHelper.nameOfRun(run, "prepare", "run")).configure(task -> task.doLast(ignored -> {
                if (!PlatformRuns.isClientRunType(runType.get())) {
                    return;
                }

                var splashConfig = gameDirectory.get().getAsFile().toPath().resolve("config/splash.properties");
                try {
                    Files.createDirectories(splashConfig.getParent());

                    var properties = new Properties();
                    if (Files.isRegularFile(splashConfig)) {
                        try (var reader = Files.newBufferedReader(splashConfig, StandardCharsets.UTF_8)) {
                            properties.load(reader);
                        }
                    }
                    properties.setProperty("enabled", "false");

                    try (var writer = Files.newBufferedWriter(splashConfig, StandardCharsets.UTF_8)) {
                        properties.store(writer, "Splash screen properties");
                    }
                } catch (IOException e) {
                    throw new UncheckedIOException("Failed to disable the legacy Forge splash screen in " + splashConfig, e);
                }
            }));
        });
    }
}
