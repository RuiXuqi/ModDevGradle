# Minecraft 1.12.2 Cleanroom support plan

Status: implementation complete and locally verified on `adapt-legacy-1.12.2`;
remote publication of NeoFormRuntime 2.0.29-legacy and Cleanroom CI enablement
remain external delivery prerequisites. The implementation is based on Unimined
`lts/1.4`, RetroFuturaGradle `master`, Cleanroom 0.5.17-alpha, and NeoFormRuntime
2.0.29-legacy artifacts inspected and executed on 2026-07-14.

This document separates verified facts from proposed design and open experiments.
It is intended to be the implementation handoff for adding Cleanroom support after
the current Forge 1.12.2 work is made testable.

## Decision

Keep one MCP/SRG toolchain and add a real platform seam with two adapters:

- Forge 1.12.2
- Cleanroom 1.12.2

Do not copy `McpForgeModDevPlugin` into a Cleanroom plugin. The mapping,
decompile/patch/recompile orchestration, AT processing, dependency remapping,
Mixin refmap generation, and SRG reobfuscation are shared. The adapters vary only
where the distributions actually differ:

1. userdev/universal/installer artifacts and metadata;
2. runtime library and native selection;
3. launch protocol and runtime Java;
4. optional ForgeGradle 2 compatibility behavior.

Cleanroom `0.5.17-alpha` is the verified implementation and fixture baseline.
The DSL does not impose a Cleanroom version range: releases and snapshots are
accepted when their userdev and installer metadata satisfy the supported schema
and capability checks. Unimined's only automated sample still targets
`0.3.0-alpha` and does not establish that version's metadata compatibility.

## Verified baseline

### ModDevGradle branch

The branch already has an independent MCP plugin:

- plugin ID registration: `build.gradle:239`
- Java 8 trampoline: `src/java8/java/net/neoforged/moddevgradle/boot/McpForgePlugin.java:6`
- main implementation: `src/mcpforge/java/net/neoforged/moddevgradle/mcpforge/internal/McpForgeModDevPlugin.java:67`
- DSL: `src/mcpforge/java/net/neoforged/moddevgradle/mcpforge/dsl/McpForgeExtension.java:18`
- settings: `src/mcpforge/java/net/neoforged/moddevgradle/mcpforge/dsl/McpForgeModdingSettings.java:16`

The useful common flow is already present:

```text
DSL
  -> MCP platform dependency and userdev metadata
  -> ModDevArtifactsWorkflow
  -> NeoFormRuntime: merge/decompile/patch/AT/recompile
  -> named Minecraft artifacts and mapping outputs
  -> dependency SRG-to-named transform
  -> compile
  -> named-to-SRG reobf
  -> userdev run templates -> DevLaunch -> platform launcher
```

The Forge 1.12.2 baseline is complete:

- `legacytest/forge1122` applies `mcpforge` and configures `mcpForge`.
- MCP Forge tests own the Forge 1.12.2 behavior moved out of `legacyforge`.
- the fixture compiles 2895 sources, produces an SRG `reobfJar`, and prepares
  the client run through the new plugin;
- incremental execution and a second configuration-cache run reuse their state;
- ForgeGradle 2 cache mirroring remains part of the Forge adapter behavior.

This is the regression baseline for every later Cleanroom phase.

### Cleanroom 0.5.17-alpha artifact contract

Locally inspected artifacts under `com.cleanroommc:cleanroom:0.5.17-alpha` show:

| Artifact | Purpose |
| --- | --- |
| `:userdev` | `config.json`, `joined.lzma`, source patches, built-in ATs |
| `:universal` | Cleanroom/Forge runtime classes |
| `:installer` | launcher `version.json`, all runtime libraries, OS rules and native classifiers |
| `:sources` | platform sources used by the userdev workflow |

Resolve all four classifier artifacts non-transitively. The published POM and
Gradle module metadata contain the producer's full dependency graph, including
Linux-specific native selectors and internal Minecraft artifacts, and are not a
portable development runtime contract. The unclassified 10.3 MB main jar also
differs from the 5.4 MB universal jar. The installer names an unclassified
Cleanroom library whose embedded bytes are the universal jar; do not resolve that
name back to the different Maven main jar. The NFRT named game already contains
the universal classes, so the installer Cleanroom entry is omitted from runs.

The userdev `config.json` is NeoForm userdev spec 2. Relevant values are:

- `notchObf = true`
- `mcp = de.oceanlabs.mcp:mcp_config:1.12.2-20260220.202731@zip`
- `binpatches = joined.lzma`
- `universal = com.cleanroommc:cleanroom:0.5.17-alpha:universal@jar`
- `sources = com.cleanroommc:cleanroom:0.5.17-alpha:sources@jar`
- `ats = ["ats/forge_at.cfg"]`
- client main: `com.cleanroommc.boot.MainClient`
- server main: `com.cleanroommc.boot.MainServer`
- inner main: `top.outlands.foundation.boot.Foundation`
- production namespace remains SRG, so the current remap/reobf direction is valid.

Run environment values include `MCP_TO_SRG`, `MCP_MAPPINGS`,
`FORGE_GROUP=com.cleanroommc`, `FORGE_VERSION`, `MC_VERSION`, and the FML client
or server tweaker. The userdev root has `spec = 2`, but Cleanroom 0.5.17 does not
publish `FORGE_SPEC` in either run and no current Cleanroom, Foundation, or
legacydev code consumes that environment variable.

Cleanroom runtime uses Java 25 and LWJGL 3. The current userdev selects LWJGL
3.4.1 bindings and the installer supplies classifiers for Windows, Linux, and
macOS architectures. It also
replaces many vanilla-era libraries with modern versions, including ASM, Netty,
Log4j, JNA/OSHI, Guava, ICU, Mixin, and Foundation.

The two dependency descriptions have different contracts and must be merged,
not treated as interchangeable sources:

- `userdev/config.json` is the development dependency contract. Its `libraries`
  entries are normal Gradle/Maven notations, include the Cleanroom platform
  libraries, and are the preferred coordinates when the same module appears in
  both inputs. It intentionally does not list the LWJGL native classifiers.
- `installer/version.json` is the launcher distribution contract. It supplies
  installer-only vanilla runtime libraries, OS rules, and native classifiers.
  Its `name` field follows the Mojang launcher format and is not always a
  resolvable Maven notation: for example,
  `org.lwjgl:lwjgl:3.4.1-unsafe` points at a download whose Maven coordinates
  are `org.lwjgl:lwjgl:3.4.1:unsafe`. Consumers must use structured download
  paths or the userdev coordinate when normalizing such entries.

The MDG Cleanroom metadata adapter therefore uses userdev libraries as the
base runtime set, supplements installer-only libraries after applying the
Cleanroom conflict filter, and selects exactly one native classifier for each
LWJGL module from installer metadata. It never replaces a valid userdev
coordinate with an installer `name` string. Unimined's current implementation
follows the same broad union (installer parsing in `parseVersionJson`, followed
by userdev libraries in its FG3 transformer), but its native classifier filter
contains an `ore.lwjgl` typo and consequently is not a reliable implementation
to copy.

The shared remap tools must also understand Java 25 class files. MCP Forge uses
`AutoRenamingTool:2.0.18` and `installertools:4.0.17`, both embedding ASM 9.9.1;
the older defaults fail on class-file major version 69 during compile or reobf.

The similarly named bridge artifacts have deliberately different scopes:

- `com.cleanroommc:lwjglx:1.0.0` contains `org.lwjgl.*` compatibility classes and
  is `compileOnly` in Cleanroom's own build;
- `com.cleanroommc:lwjglxx:1.1.21` contains `org.lwjglx.*` runtime classes and is
  listed by the current userdev;
- `LWJGLTransformer` maps the runtime `org.lwjglx.*` classes to `org.lwjgl.*`.

NFRT therefore adds `lwjglx` only to the Cleanroom recompile classpath after
excluding vanilla LWJGL 2. It must not leak into the final runtime graph. The
standalone NFRT command still detects the Cleanroom universal coordinate so it
works without MDG, but the coordinate match, exclusions, and bridge dependency
are owned by `compatibility/CleanroomRecompileClasspath`; the shared command only
invokes that policy.

Cleanroom development runs require project/mod output directories to be removed
from the ordinary JVM classpath and passed as:

```text
-Dcrl.dev.extrapath=<path-separated mod output locations>
```

This is not equivalent to setting `MOD_CLASSES` while leaving the same directories
on the system classpath.

Cleanroom 0.5.17 also requires Gradle's classes and resources outputs to remain
distinct. Its modified
`net.minecraftforge.fml.common.discovery.ModDiscoverer#findClasspathMods`
groups output paths by source-set name, recognizes a resource output by its
`resources/<sourceSet>` parent, and ignores a group with no resource directory.
The Forge 1.12.2 compatibility behavior that colocates resources with classes
must therefore be limited to the standard runtime layout.

### Reference implementation limits

Unimined confirms the artifact and run contracts but should not be copied:

- `CleanroomMinecraftTransformer.kt:140` has an `ore.lwjgl:` typo, so its native
  classifier filter does not run.
- `FG3MinecraftTransformer.kt:441` reads `ats` as a string while current Cleanroom
  publishes an array.
- its installer arguments are parsed using string splitting.
- repositories and OS/architecture behavior are modified globally.
- its test only runs `build` against 0.3.0-alpha; it does not launch Cleanroom.

RetroFuturaGradle is useful for task staging, cache behavior, AT extraction,
reobf, and its LWJGL 3 classifier table. Its 1.12.2 pipeline is nevertheless tied
to ForgeGradle 2.3, Forge universal, LaunchWrapper hacks, Java 8, and several
LWJGL 2 paths. Those implementation details are not a Cleanroom base.

## Target module design

### 1. Platform resolution module

Add an internal deep module at the point where `McpForgeModDevPlugin.enable`
currently branches on Forge/MCP versions.

```java
final class McpPlatformResolver {
    ResolvedMcpPlatform resolve(McpPlatformRequest request);
}
```

This is a real seam because it immediately has three adapters:

- `ForgeMcpPlatformAdapter` for the existing Forge and NeoForge selectors;
- `Cleanroom1122PlatformAdapter`;
- `VanillaMcpPlatformAdapter` for the existing vanilla MCP selector.

`McpPlatformRequest` snapshots the public DSL strings. `ResolvedMcpPlatform` is
immutable configuration data, not a public DSL or a Gradle service locator. It
contains only immutable values and groups:

- identity: platform kind, loader version, Minecraft version;
- artifact input: main dependency, userdev notation/classifier, installer notation;
- NFRT requirement: standard, Forge legacy MCP, or Cleanroom 1.12.2 minimum capability;
- Java profile: external tools Java and game runtime Java;
- runtime classpath profile: mod-folder discovery versus an isolated discovery
  path with a platform-provided property name;
- native profile: vanilla extraction, Forge LWJGL 2 replacement, or natives
  already supplied on the runtime classpath;
- run profile: standard, Forge 1.12.2 legacy environment, or Cleanroom metadata-driven;
- platform behavior: Mixin mapping/config transport, dependency coremod discovery,
  and additional run discovery/classpath inputs;
- compatibility profile: FG2 cache properties and the legacy Forge splash workaround;
- required repositories.

Callers should receive the resolved plan and not inspect platform names. This keeps
Cleanroom conditionals out of `ModDevArtifactsWorkflow`, `ModDevRunWorkflow`, and
task implementations.

### 1a. Shared-responsibility audit

The final implementation keeps shared code only where the interface describes a
platform-independent mechanism:

| Shared module | Retained responsibility | Why it remains shared |
| --- | --- | --- |
| `RunClasspathProfile` / `RunClasspathPartition` | Partition launch and discovery paths and encode a caller-provided discovery property | Gradle, all IDEs, and launch scripts must use one result; moving the partition into the Cleanroom adapter would duplicate launch integration |
| `RunExecutionProfile` | Select project or fixed runtime Java | Java launcher selection is independent of platform identity |
| `RunTemplateParameters` | Interpolate a map of caller-provided placeholders | The shared workflow no longer knows MCP placeholder names |
| `McpToolchainHooks` | Accept extra discovery/classpath inputs and prepared properties | These are generic run-workflow extension points with no Cleanroom constants |
| `ModDevArtifactsWorkflow` | Accept project/tools/runtime Java and repository inputs | The workflow executes supplied toolchain policy and does not select Cleanroom |
| `UserDevConfig.from(File)` | Read raw or jar-contained userdev JSON | Both representations are legitimate userdev inputs and the parser removes duplicated callers |
| NFRT `ExtensibleClasspath` | Exclude supplied Minecraft modules/groups | The operation is generic; the Cleanroom exclusion list is not |

Platform policy remains local to `Cleanroom1122PlatformAdapter` and its metadata
modules. The adapter supplies `crl.dev.extrapath`, TSRG Mixin remapping,
`crl.dev.mixin`, platform-native dependency coremod discovery, runtime-mod discovery,
early Mixin resources, Java 25, runtime-classpath natives, repositories, and
Cleanroom userdev metadata. `McpForgeModDevPlugin` executes these explicit profiles;
it does not infer them from `Kind.CLEANROOM` or from the classpath layout. Cleanroom
metadata registration and obsolete-transitive filtering are implemented by
`CleanroomUserdevSupport`, not by the shared workflow.

Configurations introduced for one discovery strategy are created only when that
strategy is selected: Forge 1.12.2 gets `mcpCoremodScan` for manifest scanning but
not `mcpRuntimeModClasspath`; Cleanroom gets the runtime-mod view but relies on its
native manifest discovery instead of the scan configuration. This avoids leaving
inactive Cleanroom model objects in Forge projects.

The final generated-classpath audit found current Cleanroom libraries rather than
Forge-era copies: ASM 9.10.1, Guava 33.6.0-jre, Log4j 2.26.0, modular Netty
4.2.15.Final, JNA 5.19.1, and LWJGL 3.4.1. There is no `asm-debug-all`, LWJGL 2,
or `netty-all` on the Cleanroom run classpath. `org.ow2.asm:asm-deprecated:7.1`
remains because dependency insight identifies it as a direct dependency of
Cleanroom 0.5.17-alpha, not a stale Forge transitive; MDG must not override that
platform compatibility artifact without an upstream Cleanroom contract change.

### 2. Userdev metadata module

Deepen `LegacyForgeMetadataTransform` into a userdev metadata module with two
artifact adapters. Keep the existing internal Gradle capabilities during the first
implementation to avoid an unrelated workflow rename.

Forge adapter:

- reads `net.minecraftforge:forge:<mc-forge>:userdev3` for 1.12.2;
- preserves current library normalization and FG2 compatibility.

Cleanroom adapter:

- reads `com.cleanroommc:cleanroom:<version>:userdev`;
- reads MC/MCP, universal, sources, libraries, ATs, runs, and spec from
  `config.json` instead of deriving them from the loader version;
- reads `:installer` `version.json` for rule-filtered runtime/native artifacts;
- creates compile, runtime, universal, config, and bundle variants required by
  `ModDevArtifactsWorkflow`;
- attaches explicit exclusions for conflicting vanilla libraries.

Do not derive a Cleanroom MCP coordinate from `0.5.17-alpha`. The current Forge
rule does that at `LegacyForgeMetadataTransform.java:42`; for Cleanroom it would
produce an invalid MCP config coordinate.

Do not trust the published Gradle module metadata as the only runtime source. The
installer version JSON is the cross-platform contract and contains OS rules for all
native classifiers.

The resolved userdev profile keeps metadata source, expected userdev specification
version, and whether userdev run templates require mapping-backed environment values
as separate capabilities. The Cleanroom metadata rule validates the root `spec`
against that profile before publishing variants. Generic plugin workflows consume
those capabilities and do not branch on the Cleanroom platform kind.

### 3. Java profile

`VersionCapabilitiesInternal.java:21` currently combines Minecraft-era behavior
with one Java number. Split the consumers without rewriting all version capability
logic:

- `toolsJavaVersion`: JDK used by NFRT external tools/recompile;
- `runtimeJavaVersion`: launcher used by `RunGameTask` and IDE runs;
- the project's Java toolchain/target remains user-facing, but Cleanroom enablement
  validates that it can consume Java 25 platform artifacts.

Defaults:

| Platform | Tools Java | Runtime Java |
| --- | ---: | ---: |
| Forge 1.12.2 | 8 | 8 |
| Cleanroom 1.12.2 | 25 | 25 |

Remove the global rule in `McpForgeModDevPlugin.java:489` that forces every 1.12.2
run to Java 8. Select a launcher from the resolved platform profile.

The ModDevGradle plugin itself can remain Java 17/Java 8-bootstrap compatible.
Do not raise its build JVM merely because the game process uses Java 25.

### 4. Runtime classpath module

Add a pure, testable module that produces a launch classpath and discovery path
from the source set runtime classpath and loaded mod outputs.

```text
Standard layout:
  launch classpath = full runtime classpath
  discovery path  = MOD_CLASSES behavior

Cleanroom layout:
  launch classpath = runtime dependencies + DevLaunch, excluding mod output dirs
  discovery path  = all loaded mod classes/resources dirs
  JVM property    = crl.dev.extrapath=<discovery path>
```

Use the same result for Gradle, IntelliJ, Eclipse, VS Code, and generated launch
scripts. Changing only `RunGameTask` would leave IDE launch configurations broken.

The partition must operate on known source-set/mod outputs, not on the heuristic
"all directories", because directory dependencies unrelated to mods may be valid
launcher dependencies.

### 5. Runtime library/native module

For Cleanroom, construct runtime libraries from structured metadata and apply
Mojang-style OS rules. At minimum remove these vanilla conflicts before adding the
Cleanroom set:

- `org.lwjgl.lwjgl:*`
- `io.netty:netty-all`
- `oshi-project:oshi-core`
- `com.ibm.icu:icu4j-core-mojang`
- obsolete JNA/HTTP libraries replaced by the Cleanroom metadata

Select exactly one native classifier per LWJGL module for the current OS/arch.
Model OS and architecture as Gradle attributes or explicit normalized values; do
not inspect the host repeatedly in ad hoc task code.

Current Cleanroom classifier jars belong on the runtime classpath. Do not feed them
through the vanilla LWJGL 2 extraction path unless a launch test proves Cleanroom
expects extraction. The existing `nativesDirectory` environment value remains part
of the client run template.

Supported classifier tests must at least cover:

- Windows x86_64 and arm64;
- Linux x86_64 and arm64;
- macOS x86_64 and arm64.

Other classifiers present in installer metadata can be enabled after CI coverage.

### 6. Run protocol adapter

Continue using the userdev run templates parsed by `UserDevConfig`. The Cleanroom
adapter adds only values not represented in the current record:

- Java 25 launcher;
- Cleanroom extra-path classpath layout;
- an explicit SRG-to-MCP mapping for `MCP_TO_SRG`;
- installer/userdev-selected runtime libraries and natives.

The root userdev `spec` should remain available as platform metadata for generic
userdev compatibility, but current Cleanroom runs do not require a `FORGE_SPEC`
environment value.

Do not hardcode `com.cleanroommc.boot.MainClient` in generic workflow code. It is
currently the verified value, but the source of truth is userdev metadata.

`MCP_TO_SRG` is a historical, directionally misleading name. Its left side must
be SRG and its right side MCP/named. Cleanroom's own current build passes a
no-parameter TSRG2 file, while its remapper also accepts a headerless TSRG v1 body.
ModDevGradle may choose either representation, but must request or convert an NFRT
result with the required direction and test its header and body. The existing
`intermediaryToNamed.srg` output cannot be accepted merely because its namespaces
sound similar.

Keep DevLaunch only if an actual Java 25 client/server smoke proves the two-stage
launch works with Foundation. Otherwise, allow the run profile to launch the
userdev main directly while retaining debugger integration through `JavaExec`.

## External DSL

Minimize public surface in the first release. Keep the existing plugin and extension
and add one mutually exclusive setting:

```groovy
plugins {
    id 'net.neoforged.moddev.mcpforge'
}

java {
    toolchain.languageVersion = JavaLanguageVersion.of(25)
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
}
```

Exactly one of `neoForgeVersion`, `forgeVersion`, `cleanroomVersion`, or
`mcpVersion` is allowed. `neoForgeVersion` remains part of the internal legacy DSL
for compatibility even though it is not a Cleanroom selector.
Reject Cleanroom with any Minecraft version other than 1.12.2 and reject a project
toolchain below Java 25 with a direct diagnostic.

Do not add user-facing LWJGL version/binding controls initially. Cleanroom owns the
tested runtime set through its metadata. Overrides would greatly expand the support
matrix and can be added later as an expert escape hatch.

## Implementation sequence

Each step should be a separately green commit.

### Phase 0: establish the Forge baseline (complete)

1. Move 1.12.2 tests from `LegacyForgeModDevPluginTest` to a new MCP plugin test.
2. Change `legacytest/forge1122` to use `mcpforge` and `mcpForge`.
3. Update the 1.12.2 documentation and CI fixture.
4. Make unit tests, configuration-cache checks, compile, reobf, and a Forge run
   preparation smoke pass before Cleanroom code is introduced.

### Phase 1: prove NFRT compatibility (complete)

Run the current compatible NFRT build directly with the Cleanroom userdev:

```text
--neoforge com.cleanroommc:cleanroom:0.5.17-alpha:userdev
--mcp-mappings de.oceanlabs.mcp:mcp_stable:39-1.12@zip
--add-repository https://repo.cleanroommc.com/releases
--add-repository https://maven.arcseekers.com/releases
--add-repository https://maven.minecraftforge.net/
--add-repository https://libraries.minecraft.net/
--dist joined
```

Add the Cleanroom snapshots repository only when resolving a snapshot version.
Use an isolated NFRT home for the clean-cache verification so a previously cached
`lzma:lzma:0.0.1` or tool artifact cannot mask a missing repository.

Verify named classes/sources, named-to-SRG, SRG-to-named, notch-to-SRG, CSV mapping,
and an explicit SRG-to-MCP result in a format accepted by Cleanroom.

If NFRT cannot consume Cleanroom spec 2, extend NFRT's generic userdev parser. Do
not implement a second decompiler/patcher pipeline inside ModDevGradle. This is the
main go/no-go gate.

NeoFormRuntime 2.0.29-legacy passes this gate with Cleanroom 0.5.17-alpha and
CodeChicken DiffPatch 2.0.0.36. The required legacy fixes are:

- normalize malformed bare blank context lines in both MCP and userdev patch zips;
- use fuzzy legacy patching after normalization, producing no rejects;
- run MCP cleanup before injecting Cleanroom sources so its `/// Copyright`
  headers remain intact;
- exclude conflicting manifest libraries from the recompile classpath without
  excluding explicit userdev libraries;
- add `com.cleanroommc:lwjglx:1.0.0` only as a compile-time compatibility jar.

The final locally published NFRT jar compiled 3195 Java sources with 97
classpath entries.
The resulting game jar contains 5209 classes, including 381 Cleanroom and 3418
Minecraft classes; the sources jar contains 3195 Java files, including 292
Cleanroom files. The isolated-home run completed in 303.47 seconds, resolving
`lzma` from Mojang libraries, `lwjglx` from Arcseekers, and MCP cleanup from Forge
Maven. A second identical run reused every cacheable pipeline node in 1.06 seconds.

NFRT exposes the SRG-to-MCP mapping as
`intermediaryToNamedMappingTsrg`, serialized as headerless TSRG v1. Its complete
mapping set is semantically identical to the existing SRG result: 3344 classes,
11915 fields, and 20817 methods, with zero class, field, or method differences.
Named-to-SRG, SRG-to-named, notch-to-SRG, CSV, and SRG-to-MCP TSRG outputs were all
written successfully.

Version 2.0.29-legacy is not yet available from a remote Maven repository. The
existing Forge CI fixture therefore remains on the remotely resolvable 2.0.27
baseline. A Cleanroom fixture must provision or resolve 2.0.29-legacy reproducibly
before pinning it in CI; `mavenLocal()` alone is not an acceptable committed setup.

### Phase 2: introduce the platform seam (complete)

1. Add `cleanroomVersion` and mutual-exclusion validation.
2. Add `McpPlatformResolver` and immutable resolved profiles.
3. Move current Forge-specific choices behind `Forge1122PlatformResolver` without
   changing behavior.
4. Replace global `McpToolchainHooks` lookup where practical with the resolved
   profiles passed to workflows.

### Phase 3: Cleanroom artifacts and metadata (complete)

1. Add content-filtered Cleanroom releases/snapshots and Arcseekers repositories.
2. Register the Cleanroom component metadata adapter. The adapter reads both the
   `userdev` `config.json` and the `installer` `version.json` through Gradle's
   repository resource accessor, then exposes the existing ModDev capabilities:
   `modDevConfig`, `modDevBundle`, `modDevModulePath`, `modDevApiElements`,
   `modDevRuntimeElements`, a default `universalJar`, and a documentation
   `sourcesElements` variant. Published `apiElements`/`runtimeElements` are
   disabled so the 10.3 MB unclassified Cleanroom jar cannot replace the 5.4 MB
   universal jar.
3. Resolve userdev/universal/sources/installer from their correct classifiers.
4. Parse arrays and objects with Gson models; coordinates from the userdev MCP
   field are kept as data (the archive suffix is removed only when selecting the
   existing MCP metadata rule). Compile metadata adds `com.cleanroommc:lwjglx`
   as a compatibility-only dependency; runtime metadata uses `lwjglxx` from the
   userdev library list and never adds `lwjglx`.
5. Feed the userdev artifact to NFRT and expose the generated mappings.
6. Add compile and reobf functional tests before adding game launch behavior.

The first metadata implementation is verified against the current
`com.cleanroommc:cleanroom:0.5.17-alpha` repository: bundle, sources, compile,
and runtime configurations resolve without local Maven publication, and the
runtime graph contains `cleanroom-0.5.17-alpha-universal.jar` rather than the
unclassified main jar. A TestKit regression uses a synthetic local Maven module
to verify the same capability and classifier selection without making the normal
test suite network-dependent. Installer native classifier selection and the associated
OS/architecture exclusions remain Phase 4 work; the installer JSON is already
parsed and validated at metadata-rule execution so that work uses the same
structured contract.

### Phase 4: Java 25, libraries, and run layout (complete)

1. Split tools/runtime Java selection and set Cleanroom to 25.
2. Add vanilla conflict exclusions and metadata-driven runtime libraries.
3. Add deterministic OS/arch native selection.
4. Implement the Cleanroom classpath partition and `crl.dev.extrapath`.
5. Add mapping placeholders from structured userdev metadata and retain root
   userdev spec as profile metadata.
6. Make Gradle and all IDE launch models consume the same prepared runtime result.

Phase 4 is locally verified for Cleanroom 0.5.17-alpha on Windows x86_64:

- Gradle runs and generated scripts select Java 25 while the Gradle 8.9 daemon
  remains on Java 21. Gradle 8.9 cannot itself run on Java 25 because its Groovy
  tooling rejects class-file major version 69, but it can provision and launch a
  Java 25 game toolchain.
- The runtime graph contains the seven LWJGL 3.4.1 Windows native jars and no
  LWJGL 2, `netty-all`, legacy OSHI, or Mojang ICU artifact. The five Paulscode
  audio libraries remain, while exclusions on the loader dependency prevent
  their POMs from reintroducing LWJGL 2 and the other obsolete modules.
- The remapping transform preserves a dedicated SpongePowered provider when a
  jar contains `MixinBootstrap` and only `org/spongepowered/**` classes. This
  avoids applying the bundled-Mixin stripping rule to the standalone
  `sponge-mixin` dependency.
- Classes and resources are absent from the system classpath and each occurs
  once in `crl.dev.extrapath`. Both launch scripts and a generated VS Code model
  use that partition. VS Code uses Gradle's split outputs, registers the source-set
  `classes` task for automatic builds, and writes the resolved Java 25 executable
  to `javaExec`. Persisted VS Code launch names and the post-processing key are both
  scoped by Eclipse project name, so same-named Forge and Cleanroom runs in a
  multi-project build cannot overwrite each other. IntelliJ and Eclipse delegate
  Cleanroom launches to the corresponding Gradle run task.
- A real server reached `Done (3.198s)` after identifying and successfully
  loading 11 mods, including `cleanroomtest`. A real client obtained an OpenGL
  4.6 window, initialized OpenAL and its sound engine, and successfully loaded
  the same 11 mods. No explicit `org.lwjgl.librarypath` was required. The smoke
  harness terminated both processes and confirmed no residual game JVM or
  listener on port 25565.
- The same source-set change leaves the Forge 1.12.2 standard layout intact:
  Java 8, colocated resources, `MOD_CLASSES`/`fml.modFolders`, compile, reobf,
  prepare, launch-script generation, and configuration-cache reuse all passed.

### Phase 5: compatibility features (complete)

Validate features independently rather than assuming Forge compatibility:

1. project AT and dependency `FMLAT`;
2. Java coremod discovery;
3. JS coremod resource-remapping applicability investigation;
4. Mixin AP/refmap and runtime config;
5. multi-source-set and multi-project mod outputs;
6. SRG reobf artifact running under an installed Cleanroom instance.

The AT slice is complete. Dependency jars are scanned from all five transitive
`mod*` buckets before remapping; their space-separated `FMLAT` entries are
merged into one deterministic, always-rewritten NFRT input. Missing declared
entries and AT read/write failures fail the task, while files named as jars that
are not ZIP archives are ignored. Focused tests cover stale rules, same-name
dependency collisions, manifest spacing, relocation stability, and I/O failures.

Both the Cleanroom and Forge 1.12.2 fixtures compile direct accesses enabled by
project, dependency, and built-in userdev ATs, then verify SRG names and packaged
`FMLAT` metadata in `reobfJar`. Cleanroom 0.5.17-alpha also emitted
`CLEANROOM_AT_SMOKE_OK` and reached the dedicated-server ready marker under Java
25; the controlled run accepted `stop` and left no game JVM or port 25565
listener. Forge passed the equivalent clean compile/reobf checks under Java 8,
including dependency AT discovery through `modApi`. Both fixtures reused the
Gradle configuration cache on the settled follow-up run.

The post-AT dependency audit confirms that Cleanroom resolves ASM 9.10.1, Netty
4.2.15.Final, Log4j 2.26.0, Guava 33.6.0-jre, OSHI 7.3.2, and JNA 5.19.1 rather
than their Forge 1.12.2 counterparts. `asm-deprecated:7.1` is a Cleanroom-owned
compatibility shim whose ASM dependencies resolve to 9.10.1, not an accidental
old ASM runtime. The separate `asm-debug-all:5.2` dependency belongs only to the
legacy Mixin annotation-processor configuration; reassess it with the Mixin
fixture rather than changing it independently.

The final plugin-side audit updates MDG's independently shaded `asm-commons`
from 9.7.1 to 9.10.1 so its bytecode library supports the same current class-file
range. It deliberately leaves Forge's isolated `asm-debug-all:5.2`, Guava, and
Gson Mixin annotation-processor helpers unchanged: they are not present on the
Cleanroom annotation-processor or game runtime classpaths, and replacing that
legacy compatibility set is a separate Forge/Mixin migration rather than part of
Cleanroom support.

The Java coremod slice is complete. Cleanroom now enables the existing coremod
compatibility capability without enabling either ForgeGradle 2 cache mirroring or
the Forge splash workaround. Project `coreModPluginPath`/`coreModClass` values
are merged lazily with user-configured `fml.coreMods.load` in the shared run
model, so Gradle runs, generated launch scripts, and IDE-delegated runs consume
the same value. Standard Forge also scans dependency `FMLCorePlugin` manifests
through a dedicated raw-SRG configuration. Both that scan and Cleanroom's named
runtime-mod view contain only the runtime-reachable `modImplementation`,
`modRuntimeOnly`, and `modApi` buckets; compile-only dependencies are excluded.

For Cleanroom development runs, project mod outputs and every runtime-reachable
mod artifact that is present on the actual run classpath are removed from the
parent JVM classpath and appended to `crl.dev.extrapath`. Ordinary runtime
libraries are not moved. Dependency coremods are then found by Cleanroom's
native manifest discovery instead of being copied into `fml.coreMods.load`.
This matches Unimined's `CleanroomMinecraftTransformer`, which filters project
output directories and entries in `provider.mods.getClasspath()` out of the
launch classpath and puts them in `crl.dev.extrapath`. Cleanroom's
`LibraryManager` treats those entries as extra mod files, while
`CoreModManager` adds them to `Launch.classLoader` before processing
command-line coremods. Leaving the same mod jar visible to both the parent
loader and Cleanroom's discovery path can give the plugin the wrong class
identity; that duplicate placement caused an observed `IFMLLoadingPlugin`
`ClassCastException` under the supported Foundation launch topology. MDG
therefore treats single-path mod ownership as a Cleanroom development-run
invariant. It is not a general Forge rule or a claim that every coremod under
every launcher must be absent from the JVM classpath; the standard Forge layout
keeps its existing classpath.

The Cleanroom fixture verifies project and dependency coremods in both generated
client/server scripts: `fml.coreMods.load` contains the project plugin, while an
independent `dependencyCoremod` source set builds a real manifest-declared
coremod jar and contributes it through `modRuntimeOnly`. The layout check
requires that jar to be absent from the system classpath and present exactly
once in `crl.dev.extrapath`. A controlled Java 25 server smoke loaded both
plugins from those distinct locations, constructed the project transformer,
applied the dependency AT, and emitted
`CLEANROOM_DEPENDENCY_COREMOD_SMOKE_OK`, `CLEANROOM_JAVA_COREMOD_TRANSFORMER_OK`,
`CLEANROOM_JAVA_COREMOD_SMOKE_OK`, and `CLEANROOM_AT_SMOKE_OK` in the same run,
then reached `Done`. It accepted `stop`,
exited with code 0, and left no launcher, game JVM, or port 25565 listener. The
settled follow-up `check` reused Gradle's configuration cache. A forced VS Code
model generation produced both Cleanroom client and server configurations with
Java 25; each classpath override excluded the project output and dependency
coremod jar while its `crl.dev.extrapath` contained those mod paths exactly once.
Forge retains the same shared coremod capability: a focused run-model regression
passed, and its
compile/AT/reobf/FG2-cache fixture remained green with configuration-cache reuse
under the temporarily selected NFRT 2.0.29-legacy; the committed fixture remains
on 2.0.27-legacy.

The Mixin compile and run-layout slice is implemented. `mixin.add(...)` now
passes the official Cleanroom Mixin AP an SRG input, `-AoutSrgFile`,
`-AoutRefMapFile`, and any additional SRG mappings. The generated sidecar uses
the `.mappings.srg` suffix and is consumed by reobf; the refmap is copied through
`processResources`, and `mixin.config(...)` writes the comma-separated
`MixinConfigs` manifest attribute for installed jars. Cleanroom uses its official
`sponge-mixin:0.20.12+mixin.0.8.7` processor without the legacy
`asm-debug-all:5.2`, Guava, and Gson AP helpers. Those helpers remain enabled for
Forge so this change does not alter its legacy processor classpath.

Cleanroom reads `crl.dev.mixin` configurations during early Mixin bootstrap,
before `CoreModManager` adds `crl.dev.extrapath` to `Launch.classLoader`.
Therefore project classes, resources, and runtime mod jars remain exclusively on
the discovery path, while a generated `build/mixin/run/<sourceSet>` directory
containing only configured Mixin JSON files and generated refmaps stays on the
launch classpath. Cleanroom runs set one comma-separated `crl.dev.mixin` system
property and omit `--mixin.config`; Forge runs retain the existing
`--mixin.config <file>` arguments. The launch-only path is represented in the
shared classpath partition and VS Code classpath override rather than being a
Cleanroom-specific launch-script exception.

Development refmap remapping uses NFRT's headerless TSRG v1
`intermediateToNamed.tsrg`, not the semantically equivalent `CL:/FD:/MD:` SRG
file. Mixin 0.8.7's `RemappingReferenceMapper` still uses SRG terminology for
this option, but its parser ignores every non-indented line and reads
tab-indented TSRG member rows. Supplying the SRG serialization therefore logged
that the file was loaded while leaving selectors such as `func_71217_p`
unchanged. The TSRG result remaps that selector back to `tick` in the named
development runtime. AP input and the reobf sidecar remain SRG; only the runtime
refmap remapping file uses TSRG on Cleanroom. Forge retains the legacy SRG
runtime-remapping input because its supported Mixin provider is independent of
Cleanroom's 0.8.7 parser.

Focused tests verify the exact `MinecraftServer.tick` SRG refmap entry, the AP
sidecar member mapping, the reobfuscated shadow method, manifest and resource
packaging, and byte equality between the AP refmap and packaged copies. The
Cleanroom fixture also verifies that the early directory contains only its
config and refmap, appears once on the parent classpath, and never enters
`crl.dev.extrapath`; the existing project outputs and dependency coremod remain
discovery-only. Forge's program-argument behavior has a separate regression
test. Its fixture also uses Sponge Mixin 0.8.5 to verify the legacy AP helper
classpath, exact refmap and sidecar entries, reobfuscated shadow member, and
config/refmap/manifest packaging without adopting Cleanroom's runtime provider.

A controlled Java 25 server run then selected the config, remapped its refmap,
mixed `CleanroomServerMixin` into `MinecraftServer`, and emitted
`CLEANROOM_MIXIN_SMOKE_OK` after the existing dependency-coremod, project-coremod,
and AT markers. It reached `Done`, accepted `stop`, exited with code 0, and left
no game JVM or port 25565 listener. The settled Cleanroom `check` and Forge
compile/AT/reobf regression both reused Gradle's configuration cache; the Forge
fixture was temporarily tested with available NFRT `2.0.29-legacy` and restored
to its committed `2.0.27-legacy` coordinate afterward.

The multi-output slice is complete. One `ModModel` now combines the Cleanroom
fixture's `main` and `multiSource` source sets with the `main` source set of a
separate Java 25 companion project. The client and server launch fixtures require
all six classes/resources directories to be absent from the parent classpath and
present exactly once in `crl.dev.extrapath`; they also require the probe classes
and marker resources to have been built. This uses the same repeated
`mod.sourceSet(...)` model as modern MDG rather than representing project outputs
as runtime mod jars. VS Code now registers the `classes` task for every loaded
mod source set, including source sets owned by another project, while retaining
its Cleanroom classpath override. The settled layout task reused Gradle's
configuration cache. A controlled development server loaded both probes and
resources, emitted `CLEANROOM_MULTI_SOURCE_SET_SMOKE_OK` and
`CLEANROOM_MULTI_PROJECT_SMOKE_OK`, reached `Done`, accepted `stop`, and left no
game JVM or port 25565 listener.

The installed-SRG slice is also complete. The official Cleanroom
`0.5.17-alpha` installer created an isolated server, and the fixture's SRG
`reobfJar` plus its dependency-AT/coremod jar were placed in the ordinary
`mods/` directory. The server was launched with Java 25 using only
`java -jar cleanroom-0.5.17-alpha.jar nogui`; its process command line contained
none of `crl.dev.extrapath`, `crl.dev.mixin`, `mixin.env.remapRefMap`, or
`mixin.env.refMapRemappingFile`. The install's `forge_early.cfg` disabled the
optional Fugue/Scalar presence warning instead of preselecting it with a
development JVM property. Cleanroom discovered the manifest coremods, applied
the dependency and project ATs, consumed the packaged `MixinConfigs`/refmap, and
emitted the two coremod markers, `CLEANROOM_AT_SMOKE_OK`, and
`CLEANROOM_MIXIN_SMOKE_OK`. It reached `Done`, accepted `stop`, exited with code
0, and left no game JVM or port 25565 listener. The development-only multi-output
markers were absent, confirming that the installed jar did not depend on source
directories or development discovery properties.

Modern Forge JavaScript coremods are not supported by Cleanroom 0.5.17-alpha.
Its `CoreModManager` consumes only manifest `FMLCorePlugin` declarations and the
distribution contains neither the `META-INF/coremods.json` loading path nor an
`ASMAPI` implementation. Cleanroom's Nashorn manager has no caller. Phase 5
therefore records JavaScript coremods as unsupported/not applicable for this
Cleanroom line rather than adding a non-functional resource-remapping path.
The source audit was performed at Cleanroom revision
`18fe2556f69aaaa448e6b7b2d4e8d365dde7f8b6` and can be repeated against the
sibling Cleanroom checkout with:

```text
rg -n "FMLCorePlugin|crl\.dev\.extrapath|fml\.coreMods\.load|coremods\.json|ASMAPI" ../Cleanroom/src/main/java/net/minecraftforge/fml/relauncher/CoreModManager.java ../Cleanroom/src/main/java
rg -n "CleanroomScriptEngineManager|NashornScriptEngine" ../Cleanroom/src/main/java
```

The result shows `crl.dev.extrapath` being added to `Launch.classLoader` before
`fml.coreMods.load`, plus the Java `FMLCorePlugin` discovery path; it produces no
`coremods.json` or `ASMAPI` implementation. The second search finds only the
script-engine manager's own declaration and implementation, with no caller.
These commands are reproducible audit aids, not substitutes for the fixture and
runtime acceptance tests.

Enable FG2 cache mirroring and old Forge coremod workarounds only where a real mod
or Cleanroom behavior requires them. They are compatibility options in the Forge
adapter, not defaults for every MCP platform.

## Acceptance matrix

| Area | Required check |
| --- | --- |
| Baseline | Forge 1.12.2 tests stay green |
| Resolution | Clean checkout resolves all Cleanroom artifacts without `mavenLocal()` |
| Compile | Java 25 mod compiles against named Cleanroom/Minecraft classes |
| Sources | IDE source attachment opens patched Cleanroom sources |
| Reobf | output is SRG and loads in production Cleanroom |
| Client | Java 25 client reaches a deterministic post-bootstrap log marker |
| Server | headless server reaches a deterministic ready/bootstrap marker, then exits |
| Classpath | mod output dirs and runtime mod artifacts are absent from the system classpath and present once in `crl.dev.extrapath` |
| LWJGL | exactly one classifier per native module for each tested OS/arch |
| Conflicts | no LWJGL 2, `netty-all`, old OSHI, or Mojang ICU remains in Cleanroom runtime graph |
| AT | project and dependency ATs affect compiled/runtime classes |
| Mixin | refmap is generated, reobfuscated, packaged, and accepted at runtime |
| Coremod | Java and JS coremod fixtures load where supported |
| Cache | second build is up-to-date/build-cache hit; no host-specific cache poisoning |
| Config cache | compile, reobf, prepare client, and prepare server reuse configuration cache |
| IDEs | IntelliJ plus at least one generated Eclipse/VS Code launch uses Java 25 and the same classpath partition |

The reproducible fixture is pinned to the verified `0.5.17-alpha` baseline. The
plugin itself does not restrict Cleanroom versions; later releases and snapshots
remain selectable, with metadata schema and capability validation acting as the
compatibility guard. A separate scheduled job may probe additional versions
without changing the stable fixture.

## Open experiment

Which additional Cleanroom releases are worth adding to the verified compatibility
matrix under the current artifact schema? Accepting a version through the DSL does
not claim that it has been independently validated; the `0.3.0-alpha` Unimined
sample is not sufficient evidence for adding it to that matrix.

## Explicit non-goals

- No copied Unimined inheritance tree.
- No copied RFG ForgeGradle 2 launcher hacks.
- No parallel Cleanroom decompile/remap implementation inside ModDevGradle.
- No global repository mutation or unconditional `mavenLocal()`.
- No host-OS decisions hidden inside cacheable transforms without normalized inputs.
- No claim of support based only on `build`; actual client/server bootstrap is required.
