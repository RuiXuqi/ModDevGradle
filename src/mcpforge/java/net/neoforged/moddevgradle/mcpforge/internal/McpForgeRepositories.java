package net.neoforged.moddevgradle.mcpforge.internal;

import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.jar.JarFile;
import org.gradle.api.GradleException;
import org.gradle.api.Project;
import org.gradle.api.artifacts.dsl.RepositoryHandler;

/**
 * The repositories the artifacts of the selected platform are resolved from. Which ones are needed follows from the
 * platform the user picked, so unlike the repositories of the legacyforge plugin these cannot be declared while the
 * plugin is being applied.
 */
final class McpForgeRepositories {
    private final Project project;
    private final List<String> neoFormRuntimeUrls;

    private McpForgeRepositories(Project project, List<String> neoFormRuntimeUrls) {
        this.project = project;
        this.neoFormRuntimeUrls = neoFormRuntimeUrls;
    }

    static McpForgeRepositories declare(
            Project project,
            List<ResolvedMcpPlatform.RequiredRepository> requiredRepositories) {
        for (var requiredRepository : requiredRepositories) {
            switch (requiredRepository) {
                case MOJANG_LIBRARIES -> {
                    // LegacyRepositoriesPlugin already owns this repository.
                }
                case FORGE -> {
                    // LegacyRepositoriesPlugin owns the primary (POM-based) MinecraftForge repository.
                    // Legacy MCP-era modules on the Forge Maven are partially jar-only (no POM published), e.g.
                    // net.minecraftforge:legacydev pulled in through the Forge 1.12.2 userdev3 library list.
                    // Gradle's default metadata sources reject those, so add a scoped fallback that also accepts
                    // plain artifacts. It is only consulted when the primary repository finds no POM.
                    declareForgeArtifactMetadataRepository(project, requiredRepository);
                }
                case MAVEN_CENTRAL -> {
                    if (project.getRepositories().findByName(RepositoryHandler.DEFAULT_MAVEN_CENTRAL_REPO_NAME) == null) {
                        project.getRepositories().mavenCentral();
                    }
                }
                case CLEANROOM_RELEASES -> declareMavenRepository(
                        project, "Cleanroom Releases", requiredRepository, false);
                case CLEANROOM_SNAPSHOTS -> declareMavenRepository(
                        project, "Cleanroom Snapshots", requiredRepository, true);
                case ARCSEEKERS_RELEASES -> declareMavenRepository(
                        project, "Arcseekers Releases", requiredRepository, false);
                case APPLE_SILICON_LWJGL2 -> declareAppleSiliconLwjgl2Repository(project, requiredRepository);
                case JAVA_OBJECTIVE_C_BRIDGE -> declareJavaObjectiveCBridgeRepository(project, requiredRepository);
            }
        }
        if (requiredRepositories.contains(ResolvedMcpPlatform.RequiredRepository.CLEANROOM_RELEASES)
                || requiredRepositories.contains(ResolvedMcpPlatform.RequiredRepository.CLEANROOM_SNAPSHOTS)) {
            prioritizeMavenCentralBeforeMojang(project.getRepositories());
        }
        return new McpForgeRepositories(
                project,
                requiredRepositories.stream()
                        .filter(ResolvedMcpPlatform.RequiredRepository::usedByNeoFormRuntime)
                        .map(ResolvedMcpPlatform.RequiredRepository::url)
                        .distinct()
                        .toList());
    }

    /** The repository URLs NeoFormRuntime resolves the platform's build inputs from on its own. */
    List<String> neoFormRuntimeUrls() {
        return neoFormRuntimeUrls;
    }

    /**
     * Resolves {@code artifactNotation} from the declared repositories as a plain artifact and returns the text of
     * {@code entryName} inside it. Static-version artifacts stay in Gradle's dependency cache indefinitely, unlike
     * repository resources read from within a component metadata rule, which expire and re-download after 24 hours.
     */
    String readArtifactEntry(String artifactNotation, String entryName) {
        var configuration = project.getConfigurations().detachedConfiguration(
                project.getDependencyFactory().create(artifactNotation));
        configuration.setTransitive(false);
        var files = configuration.resolve();
        if (files.size() != 1) {
            throw new GradleException("Expected exactly one file for " + artifactNotation + ", got " + files);
        }
        return readJarEntry(files.iterator().next(), entryName);
    }

    private static String readJarEntry(File jar, String entryName) {
        try (var jarFile = new JarFile(jar, false)) {
            var entry = jarFile.getEntry(entryName);
            if (entry == null) {
                throw new GradleException("Couldn't find " + entryName + " in " + jar);
            }
            try (var in = jarFile.getInputStream(entry)) {
                return new String(in.readAllBytes(), StandardCharsets.UTF_8);
            }
        } catch (IOException e) {
            throw new GradleException("Failed to read " + entryName + " from " + jar, e);
        }
    }

    private static void prioritizeMavenCentralBeforeMojang(RepositoryHandler repositories) {
        var central = repositories.findByName(RepositoryHandler.DEFAULT_MAVEN_CENTRAL_REPO_NAME);
        var mojang = repositories.findByName("Mojang Minecraft Libraries");
        if (central == null || mojang == null) {
            return;
        }
        var centralIndex = repositories.indexOf(central);
        var mojangIndex = repositories.indexOf(mojang);
        if (centralIndex < mojangIndex) {
            return;
        }
        repositories.remove(central);
        repositories.add(mojangIndex, central);
    }

    private static void declareForgeArtifactMetadataRepository(
            Project project,
            ResolvedMcpPlatform.RequiredRepository requiredRepository) {
        var name = "MinecraftForge (artifact metadata)";
        if (project.getRepositories().findByName(name) != null) {
            return;
        }
        project.getRepositories().maven(repository -> {
            repository.setName(name);
            repository.setUrl(URI.create(requiredRepository.url()));
            repository.metadataSources(sources -> {
                sources.mavenPom();
                sources.artifact();
            });
            // Scoped to the groups the toolchain resolves from the Forge Maven through Gradle; jar-only modules
            // exist in both (legacydev under net.minecraftforge, MCP data zips under de.oceanlabs.mcp).
            repository.content(content -> {
                content.includeGroup("net.minecraftforge");
                content.includeGroup("de.oceanlabs.mcp");
            });
        });
    }

    private static void declareMavenRepository(
            Project project,
            String name,
            ResolvedMcpPlatform.RequiredRepository requiredRepository,
            boolean snapshots) {
        if (project.getRepositories().findByName(name) != null) {
            return;
        }
        project.getRepositories().maven(repository -> {
            repository.setName(name);
            repository.setUrl(URI.create(requiredRepository.url()));
            repository.mavenContent(content -> {
                if (snapshots) {
                    content.snapshotsOnly();
                } else {
                    content.releasesOnly();
                }
            });
            repository.content(content -> {
                content.excludeGroup("curse.maven");
                switch (requiredRepository) {
                    case CLEANROOM_RELEASES, CLEANROOM_SNAPSHOTS -> {
                        content.includeGroup("com.cleanroommc");
                        content.includeGroup("top.outlands");
                    }
                    case ARCSEEKERS_RELEASES -> {
                        content.includeModule("com.cleanroommc", "lwjglx");
                        content.includeModule("com.cleanroommc", "sponge-mixin");
                        content.includeModule("de.oceanlabs.mcp", "mcp_config");
                    }
                    default -> throw new IllegalArgumentException(
                            "Unsupported filtered Maven repository " + requiredRepository);
                }
            });
        });
    }

    private static void declareAppleSiliconLwjgl2Repository(
            Project project,
            ResolvedMcpPlatform.RequiredRepository requiredRepository) {
        if (project.getRepositories().findByName("MinecraftMachina Apple Silicon LWJGL2") != null) {
            return;
        }
        var repositories = project.getRepositories();
        repositories.ivy(repository -> {
            repository.setName("MinecraftMachina Apple Silicon LWJGL2");
            repository.setUrl(URI.create(requiredRepository.url()));
            repository.patternLayout(layout -> layout.artifact("[module]-2.9.4-nightly-20150209-[classifier].[ext]"));
            repository.metadataSources(sources -> sources.artifact());
            repository.content(content -> {
                content.includeModule("org.lwjgl.lwjgl", "lwjgl");
                content.includeModule("org.lwjgl.lwjgl", "lwjgl-platform");
                content.includeModule("org.lwjgl.lwjgl", "lwjgl_util");
            });
        });
    }

    private static void declareJavaObjectiveCBridgeRepository(
            Project project,
            ResolvedMcpPlatform.RequiredRepository requiredRepository) {
        if (project.getRepositories().findByName("MinecraftMachina Java Objective-C Bridge") != null) {
            return;
        }
        project.getRepositories().ivy(repository -> {
            repository.setName("MinecraftMachina Java Objective-C Bridge");
            repository.setUrl(URI.create(requiredRepository.url()));
            repository.patternLayout(layout -> layout.artifact("[module]-1.1.[ext]"));
            repository.metadataSources(sources -> sources.artifact());
            repository.content(content -> content.includeModule("ca.weblite", "java-objc-bridge"));
        });
    }
}
