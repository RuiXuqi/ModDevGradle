# ModDevGradle Legacy Forge Plugin
ModDevGradle has a secondary plugin (ID: `net.neoforged.moddev.legacyforge`, released alongside the normal plugin with the same version)
that adds support for developing mods against MinecraftForge and Vanilla Minecraft versions 1.12.2 up to 1.20.1.

The legacy plugin is an "addon" plugin, meaning it operates on top of the normal plugin. This means that the APIs normally used
are also available when using the legacy plugin.

## Basic Usage for MinecraftForge Mods
An example `build.gradle` file for developing a mod against MinecraftForge for 1.20.1 is provided below:
```groovy
plugins {
    // Apply the plugin. You can find the latest version at https://projects.neoforged.net/neoforged/ModDevGradle
    id 'net.neoforged.moddev.legacyforge' version '2.0.28-beta'
}

legacyForge {
    // Develop against MinecraftForge version 47.3.0 for 1.20.1 (the versions can be found at https://files.minecraftforge.net/)
    version = "1.20.1-47.3.0"
    
    // Validate AT files and raise errors when they have invalid targets
    // This option is false by default, but turning it on is recommended
    validateAccessTransformers = true

    runs {
        client {
            client()
        }
        data {
            data()
        }
        server {
            server()
        }
    }

    mods {
        testproject {
            sourceSet sourceSets.main
        }
    }
}
```

Minecraft 1.12.2 uses the isolated MCP toolchain plugin:

```groovy
plugins {
    id 'net.neoforged.moddev.mcpforge' version '<version>'
}

mcpForge {
    enable {
        forgeVersion = "1.12.2-14.23.5.2860"
        mcpMappings = "de.oceanlabs.mcp:mcp_stable:39-1.12@zip"
    }
}
```

MDG will use Forge's `userdev3` artifact for 1.12.2. This requires an NFRT build with legacy MCP support
(`--mcp-mappings` and the legacy MCP mapping result IDs). Until that NFRT release is the MDG default, set
`neoFormRuntime.version` to a compatible published version or substitute a local NFRT legacy build.

NFRT's 1.12.2 legacy MCP pipeline uses `de.oceanlabs.mcp:mcp_stable:39-1.12@zip` by default; if you need a
different MCP CSV mapping zip, configure it explicitly:

```groovy
mcpForge {
    enable {
        forgeVersion = "1.12.2-14.23.5.2860"
        mcpMappings = "de.oceanlabs.mcp:mcp_stable:39-1.12@zip"
    }
}
```

### Cleanroom 1.12.2

Cleanroom support uses the same isolated MCP toolchain plugin. The currently verified Cleanroom version is
`0.5.17-alpha`; both the mod project and game runs require Java 25.

```groovy
plugins {
    id 'net.neoforged.moddev.mcpforge' version '<version>'
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

neoFormRuntime {
    version = '2.0.29-legacy'
}

mcpForge {
    enable {
        cleanroomVersion = '0.5.17-alpha'
        mcpMappings = 'de.oceanlabs.mcp:mcp_stable:39-1.12@zip'
    }

    runs {
        client { client() }
        server { server() }
    }

    mods {
        examplemod {
            sourceSet sourceSets.main
        }
    }
}
```

NFRT `2.0.29-legacy` is not published remotely yet. Until it is available from the configured repositories,
publish the matching `legacy` branch of NeoFormRuntime to Maven Local and add `mavenLocal()` to the project's
repositories. This is a pre-release provisioning requirement, not a repository that the plugin adds globally.
Use Gradle 9.1 or newer when running the Gradle daemon on Java 25; Gradle 9.6.1 is the currently verified
baseline. MDG uses the same Java 25 toolchain for Cleanroom artifact preparation and game launches, so a
Cleanroom-only workspace does not need Java 21 installed.

MDG reads Cleanroom's userdev and installer metadata to select LWJGL 3.4.1 modules and exactly one matching
native classifier for the current operating system and architecture; do not add LWJGL 2 or native jars manually.
The full client and server runtime smoke tests currently cover Windows x86_64. Other supported native classifiers
are selected from the same metadata but have not received the same end-to-end runtime smoke coverage yet.

Cleanroom development runs keep mod outputs and runtime mod jars off the parent JVM classpath and expose them
through `crl.dev.extrapath`. MDG configures this automatically for Gradle and IDE-delegated runs. The
`reobfJar` output uses SRG names and is the artifact to install or publish.

## Reobfuscating artifacts
Forge used SRG mappings as intermediary mappings in 1.20.1 and below. While your mod is developed against the mappings provided
by Mojang (known as official mappings), you need to reobfuscate it to SRG mappings for it to work in production.  
Reobfuscation will automatically be configured for the `jar` task; the non-obfuscated jar will be moved to `build/devlibs`
and will not be published in favour of the reobfuscated variant. You should upload the `reobfJar` task's output when using a
task to upload to a mod hosting platform.

You may reobfuscate other jar tasks using `obfuscation.reobfuscate(TaskProvider<AbstractArchiveTask>, SourceSet, Action<RemapJarTask>)`.

For instance, if you want to reobfuscate a `shadowJar` task:
```groovy
shadowJar {
    archiveClassifier = 'all'
}

obfuscation {
    // Reobfuscate the shadowJar task, using the classpath of the main sourceset for properly remapping inherited members
    // This will place the original shadow jar in build/devlibs while putting this reobfuscated version in build/libs
    reobfuscate(tasks.named('shadowJar'), sourceSets.main)
}
```

When reobfuscating a jar, it will be replaced in publications with the obfuscated version to avoid publishing jars that aren't mapped to SRG.

## Remapping Mod Dependencies
As published mods are using intermediary mappings, you must remap them to official mappings before being able to use them as a dependencies.  
ModDevGradle creates configurations that will automatically remap dependencies added to them from SRG mappings to official mappings.

With the `legacyforge` plugin these configurations are not transitive, so you must manually add transitive dependencies of the mods you are adding. This is a compatibility limitation of its dependency-attribute wiring.

With the isolated `mcpforge` plugin used by Forge and Cleanroom 1.12.2, these configurations are transitive. MDG resolves that graph separately from the platform and ordinary Java dependency graphs. It remaps only artifacts whose bytecode contains mapped SRG member names; neutral transitive libraries remain their original Gradle artifacts. Runtime mod discovery is also content-aware and recognizes `mcmod.info`, coremod manifest metadata, and Forge `@Mod` annotations.

The following configurations are created automatically and are children of the configurations without the `mod` prefix:
- `modImplementation`
- `modRuntimeOnly`
- `modCompileOnly`
- `modApi` (only if the `java-library` plugin is applied)
- `modCompileOnlyApi` (only if the `java-library` plugin is applied)

You may create your own remapping configurations using `obfuscation.createRemappingConfiguration(Configuration)`:
```groovy
configurations {
    // Create a custom configuration named "custom"
    custom
}

obfuscation {
    // Create a configuration named "modCustom" that remaps its dependencies and then adds them to the "custom" configuration
    createRemappingConfiguration(configurations.custom)
}
```

## Vanilla Mode

You can get dependencies for Vanilla Minecraft added to your project by using the `mcpVersion` property instead of
setting the `version` property.

```groovy
legacyForge {
    // This adds Minecraft 1.20.1 as a dependency to the main source set.
    mcpVersion = "1.20.1"
}
```

## Disabling Decompilation and Recompilation
As of MDG Legacy 2.0.124, the decompilation/recompilation pipeline can be disabled, similarly to the regular plugin,
and starting in MDG 2.0.136, it is disabled by default in CI environments (if the `CI` environment variable is set to `true`).

To disable it manually, use the following:
```groovy
legacyForge {
    enable {
        forgeVersion = "..." // or mcpVersion = "..." if running in Vanilla mode
        disableRecompilation = true
    }
}
```

## Mixins

You need to create so-called "refmaps" for Mixin, which convert the names you used to declare injection points and reference other parts of Minecraft code to the names used at runtime (SRG).

This is usually done by including the Mixin annotation processor in your build:

```groovy
dependencies {
    annotationProcessor 'org.spongepowered:mixin:0.8.5:processor'
    // If you have additional source sets that contain Mixins, you also need to apply the AP to those
    // For example if you have a "client" source set:
    clientAnnotationProcessor 'org.spongepowered:mixin:0.8.5:processor'
}
```

You need to let the AP know about your Mixin configuration files, and how you'd like your refmap to be named for each 
of the source sets that contain mixins:

```groovy
mixin {
    add sourceSets.main, 'mixins.mymod.refmap.json'
    config 'mixins.mymod.json' // This can be done for multiple configs
}
```

The refmap name is used verbatim for the resource inside your jar and for the file generated below `build/mixin`;
the mapping sidecar handed to reobfuscation gets an additional `.mappings.srg`/`.mappings.tsrg` suffix. The Mixin AP
only writes those files when it actually finds references that need obfuscating. MDG respects that decision and does
not fabricate placeholders: reobfuscation skips a mapping file that was never written (run with `--info` to see which
ones were skipped), and a refmap that does not exist is simply not packaged into the jar.

On 1.12.2 (`net.neoforged.moddev.mcpforge`), the unshaded Mixin AP jar needs its own runtime dependencies on the
annotation processor path. MDG does not add them for you — only your build knows which AP flavour it uses — so declare
them alongside the processor:

```groovy
dependencies {
    annotationProcessor 'org.spongepowered:mixin:0.8.5'
    annotationProcessor 'org.ow2.asm:asm-debug-all:5.2'
    annotationProcessor 'com.google.guava:guava:32.1.2-jre'
    annotationProcessor 'com.google.code.gson:gson:2.8.9'
}
```

A shaded processor artifact such as `org.spongepowered:mixin:0.8.5:processor`, or a modern Mixin fork like Cleanroom's
`com.cleanroommc:sponge-mixin`, already bundles what it needs; do not add the helpers in that case. If the AP silently
fails to start because a dependency is missing, the symptom is a build that succeeds with no refmap in the jar.

Please note, you also have to add the `MixinConfigs` attribute to your Jar manifest for your Mixins to load in production. Such as this way:

```groovy
jar {
    manifest.attributes([
        "MixinConfigs": "mixins.mymod.json"
    ])
}
```

## Effects of enabling legacy forge modding

Enabling modding in the legacyForge extension triggers the creation of various intermediary (SRG) to named (official) mapping files used by various parts of the toolchain, such as
mod reobfuscation and runtime naming services.

Reobfuscation to the intermediary mappings will automatically be configured for the `jar` task, the non-obfuscated jar will have a `-dev` classifier
and will not be published in favour of the reobfuscated variant.
