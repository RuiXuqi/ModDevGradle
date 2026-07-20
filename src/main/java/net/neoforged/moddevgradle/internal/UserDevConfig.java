package net.neoforged.moddevgradle.internal;

import com.google.gson.Gson;
import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Serializable;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.zip.ZipFile;
import org.gradle.api.GradleException;

/**
 * Sourced from the userdev config json. The run templates are the only thing that we use.
 */
public record UserDevConfig(Map<String, UserDevRunType> runs) implements Serializable {
    public static UserDevConfig from(InputStream in) {
        return new Gson().fromJson(new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8)), UserDevConfig.class);
    }

    public static UserDevConfig from(File userDevFile) {
        if (userDevFile.getName().endsWith(".jar")) {
            try (var zip = new ZipFile(userDevFile)) {
                var configJson = zip.getEntry("config.json");
                if (configJson != null) {
                    try (var in = zip.getInputStream(configJson)) {
                        return from(in);
                    }
                }
            } catch (IOException e) {
                throw new GradleException("Failed to read userdev config file from Jar-file " + userDevFile, e);
            }
        }

        try (var in = java.nio.file.Files.newInputStream(userDevFile.toPath())) {
            return from(in);
        } catch (IOException e) {
            throw new GradleException("Failed to read userdev config file from " + userDevFile, e);
        }
    }
}
