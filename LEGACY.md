# ModDevGradle Legacy Forge Plugin
ModDevGradle has a secondary plugin (ID: `net.neoforged.moddev.legacyforge`, released alongside the normal plugin with the same version)
that adds support for developing mods against MinecraftForge and Vanilla Minecraft versions 1.17 up to 1.20.1.
Minecraft 1.12.2 is served by a separate plugin, `net.neoforged.moddev.mcpforge`; see [its section](#minecraft-1122) below.

The legacy plugin is an "addon" plugin, meaning it operates on top of the normal plugin. This means that the APIs normally used
are also available when using the legacy plugin.

## Applying this fork

This fork is published to Maven Central as `io.github.ruixuqi:moddev-gradle` (see
[its versions](https://central.sonatype.com/artifact/io.github.ruixuqi/moddev-gradle)), not to the Gradle Plugin
Portal, and it keeps the `net.neoforged.moddev.*` plugin ids. The Portal has plugins under those ids already — the
upstream ones — so a bare `plugins { id '...' version '...' }` would resolve upstream instead of this fork. Point the
ids at the fork's artifact in `settings.gradle`:

```groovy
pluginManagement {
    repositories {
        mavenCentral()
        gradlePluginPortal()
    }
    resolutionStrategy {
        eachPlugin {
            if (requested.id.namespace == 'net.neoforged.moddev') {
                useModule("io.github.ruixuqi:moddev-gradle:${requested.version}")
            }
        }
    }
}
```

Then apply the plugin with the fork's version, e.g. `id 'net.neoforged.moddev.mcpforge' version '2.0.198-legacy'`.
The same block covers `net.neoforged.moddev` and `net.neoforged.moddev.legacyforge`.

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

### Minecraft 1.12.2

Minecraft 1.12.2 uses the isolated MCP toolchain plugin:

```groovy
plugins {
    id 'net.neoforged.moddev.mcpforge' version '<version>'
}

java {
    toolchain {
        // Forge 1.12.2 runs on Java 8. Gradle provisions a JDK 8 automatically when the
        // foojay-resolver-convention plugin is applied in settings.gradle.
        languageVersion = JavaLanguageVersion.of(8)
    }
}

mcpForge {
    enable {
        forgeVersion = "1.12.2-14.23.5.2860"
        mcpMappings = "de.oceanlabs.mcp:mcp_stable:39-1.12@zip"
    }
}
```

MDG will use Forge's `userdev3` artifact for 1.12.2. This requires an NFRT build with legacy MCP support
(`--mcp-mappings` and the legacy MCP mapping result IDs); MDG defaults NFRT to `2.0.52-legacy`, which has it.
`neoFormRuntime.version` therefore only needs setting to pin an older NFRT deliberately, which opts out of the
NFRT build this MDG release was tested against.

NFRT's 1.12.2 legacy MCP pipeline defaults to `de.oceanlabs.mcp:mcp_stable:39-1.12@zip`, so `mcpMappings` is
optional and only overrides that default. It does have a second effect: when it is set, MDG mirrors the MCP data
into the ForgeGradle-2 cache layout (`populateForgeGradleMcpCache`) and hands the runs the
`net.minecraftforge.gradle.GradleStart.*` properties pointing at it. Mods that read their mappings the
ForgeGradle-2 way — CodeChickenLib and friends — need that, so leave `mcpMappings` set if your dependencies do.
Cleanroom's loader does not read those properties, so the mirroring is skipped there.

Coming from ForgeGradle 2 or RetroFuturaGradle, the mapping is direct: `mcpMappings` takes the same
`de.oceanlabs.mcp:mcp_stable:<mappings>-1.12@zip` coordinate the `mappings` channel resolved to, the
coremod project properties `coreModPluginPath` / `coreModClass` / `modGroup` keep working, and the
ForgeGradle-2 MCP cache is populated so scripts and tools that hardcode it keep finding the mappings. The
`minecraft { }` block is replaced by `mcpForge { enable { } }` shown above; `reobfJar` stays the publishable
artifact.

### Cleanroom 1.12.2

Cleanroom support uses the same isolated MCP toolchain plugin. The currently verified Cleanroom version is
`0.6.10-alpha`; both the mod project and game runs require Java 25.

```groovy
plugins {
    id 'net.neoforged.moddev.mcpforge' version '<version>'
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

mcpForge {
    enable {
        cleanroomVersion = '0.6.14-alpha'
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

Cleanroom 1.12.2 needs the same NFRT build as Forge 1.12.2. MDG's default, `2.0.52-legacy`, covers Cleanroom
spec 2, patched-source recompilation, and SRG-to-MCP TSRG support, so no `neoFormRuntime` block is needed.
Use Gradle 9.1 or newer when running the Gradle daemon on Java 25; Gradle 9 is the currently verified
baseline. MDG uses the same Java 25 toolchain for Cleanroom artifact preparation and game launches, so a
Cleanroom-only workspace does not need Java 21 installed.

MDG reads Cleanroom's userdev and installer metadata to select LWJGL 3.4.1 modules and exactly one matching
native classifier for the current operating system and architecture; do not add LWJGL 2 or native jars manually.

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
As of MDG Legacy 2.0.124, the decompilation/recompilation pipeline can be disabled, similarly to the regular plugin;
starting in MDG 2.0.136, it is disabled by default in CI environments (if the `CI` environment variable is set to
`true`). The `net.neoforged.moddev.mcpforge` plugin does not support this: its toolchain only has a recompile path.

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

On 1.12.2 (`net.neoforged.moddev.mcpforge`), the plugin can write that attribute for you from the configs you declared,
controlled by the `writeConfigsToJarManifest` toggle of the `mixin` block:

```groovy
mixin {
    config 'mixins.mymod.json'
    writeConfigsToJarManifest = true
}
```

It defaults to `true` on Cleanroom, whose loader is the only one that reads `MixinConfigs`, and to `false` on Forge and
in Vanilla mode, where the configs reach the game as `--mixin.config` arguments instead. Turn it on if you ship to a
loader that does read the attribute, and off if you would rather write the attribute yourself. Since the platform
default is only a convention, your own value wins whether you set it before or after `mcpForge { enable { } }`.

### Choosing the Mixin runtime on 1.12.2

While a mod dependency is remapped, any `org.spongepowered.asm.*` classes it bundles are removed, so that an old Mixin
copy shipped inside a mod jar cannot shadow the Mixin version your workspace is meant to run on. The jars that are
*supposed* to supply Mixin — MixinBooter, a cleanmix-style provider, or the Mixin jar itself — have to be declared, or
they get stripped like everything else:

```groovy
mcpForge {
    mixinProvider 'zone.rong:mixinbooter:10.7'
    // ...
}
```

If a run fails with `ClassNotFoundException: org.spongepowered.asm.launch.MixinBootstrap` or your mixins silently do
not apply, the jar providing Mixin is missing from this list.

## Effects of enabling legacy forge modding

Enabling modding in the legacyForge extension triggers the creation of various intermediary (SRG) to named (official) mapping files used by various parts of the toolchain, such as
mod reobfuscation and runtime naming services.

Reobfuscation to the intermediary mappings will automatically be configured for the `jar` task, the non-obfuscated jar will have a `-dev` classifier
and will not be published in favour of the reobfuscated variant.
