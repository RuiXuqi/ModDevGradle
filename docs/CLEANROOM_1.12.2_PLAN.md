# Minecraft 1.12.2 Cleanroom support plan

Status: design proposal based on the `adapt-legacy-1.12.2` branch, Unimined
`lts/1.4`, RetroFuturaGradle `master`, and locally cached Cleanroom 0.5.12-alpha
artifacts inspected on 2026-07-14.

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

The first supported Cleanroom line should be the current 0.5.x artifact layout.
Older 0.3.x support is a separate compatibility decision because Unimined's only
automated sample still targets 0.3.0-alpha and does not represent current metadata.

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

The branch is not yet a reliable baseline:

- `legacytest/forge1122/build.gradle:1` still applies `legacyforge`, not `mcpforge`.
- `LEGACY.md:44` still documents the old entry point.
- tests under `src/test/.../legacyforge` assert behavior moved to `mcpforge`.
- no CI fixture exercises the new plugin ID.

Cleanroom work must not begin by stacking changes on these stale fixtures. First
make Forge 1.12.2 green through the new plugin.

### Cleanroom 0.5.12-alpha artifact contract

Locally inspected artifacts under `com.cleanroommc:cleanroom:0.5.12-alpha` show:

| Artifact | Purpose |
| --- | --- |
| `:userdev` | `config.json`, `joined.lzma`, source patches, built-in ATs |
| `:universal` | Cleanroom/Forge runtime classes |
| `:installer` | launcher `version.json`, all runtime libraries, OS rules and native classifiers |
| `:sources` | platform sources used by the userdev workflow |

The userdev `config.json` is NeoForm userdev spec 2. Relevant values are:

- `notchObf = true`
- `mcp = de.oceanlabs.mcp:mcp_config:1.12.2-20260220.202731@zip`
- `binpatches = joined.lzma`
- `universal = com.cleanroommc:cleanroom:0.5.12-alpha:universal@jar`
- `sources = com.cleanroommc:cleanroom:0.5.12-alpha:sources@jar`
- `ats = ["ats/forge_at.cfg"]`
- client main: `com.cleanroommc.boot.MainClient`
- server main: `com.cleanroommc.boot.MainServer`
- inner main: `top.outlands.foundation.boot.Foundation`
- production namespace remains SRG, so the current remap/reobf direction is valid.

Run environment values include `MCP_TO_SRG`, `MCP_MAPPINGS`,
`FORGE_GROUP=com.cleanroommc`, `FORGE_VERSION`, `MC_VERSION`, and the FML client
or server tweaker. Userdev spec must also be exposed as `FORGE_SPEC=2`.

Cleanroom runtime uses Java 25 and LWJGL 3. The current installer contains LWJGL
3.3.6 bindings and classifiers for Windows, Linux, and macOS architectures. It also
replaces many vanilla-era libraries with modern versions, including ASM, Netty,
Log4j, JNA/OSHI, Guava, ICU, Mixin, and Foundation.

Cleanroom development runs require project/mod output directories to be removed
from the ordinary JVM classpath and passed as:

```text
-Dcrl.dev.extrapath=<path-separated mod output locations>
```

This is not equivalent to setting `MOD_CLASSES` while leaving the same directories
on the system classpath.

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
interface McpPlatformResolver {
    ResolvedMcpPlatform resolve(Project project, McpForgeModdingSettings settings);
}
```

This is a real seam because it immediately has two adapters:

- `Forge1122PlatformResolver`
- `Cleanroom1122PlatformResolver`

`ResolvedMcpPlatform` is immutable configuration data, not a public DSL. It should
carry Provider-backed values where resolution is lazy. It groups:

- identity: platform kind, loader version, Minecraft version;
- artifact input: main dependency, userdev notation/classifier, installer notation;
- Java profile: external tools Java and game runtime Java;
- runtime profile: standard versus Cleanroom extra-path classpath layout;
- native profile: vanilla extraction, Forge LWJGL 2 replacement, or Cleanroom
  classifier-on-runtime-classpath;
- compatibility profile: FG2 cache properties, coremod discovery, splash workaround;
- required repositories.

Callers should receive the resolved plan and not inspect platform names. This keeps
Cleanroom conditionals out of `ModDevArtifactsWorkflow`, `ModDevRunWorkflow`, and
task implementations.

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

Do not derive a Cleanroom MCP coordinate from `0.5.12-alpha`. The current Forge
rule does that at `LegacyForgeMetadataTransform.java:42`; for Cleanroom it would
produce an invalid `mcp_config:0.5.12`.

Do not trust the published Gradle module metadata as the only runtime source. The
installer version JSON is the cross-platform contract and contains OS rules for all
native classifiers.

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

- `FORGE_SPEC` from root userdev `spec`;
- Java 25 launcher;
- Cleanroom extra-path classpath layout;
- exact `MCP_TO_SRG` TSRG v1 file expected by Cleanroom;
- installer/userdev-selected runtime libraries and natives.

Do not hardcode `com.cleanroommc.boot.MainClient` in generic workflow code. It is
currently the verified value, but the source of truth is userdev metadata.

`MCP_TO_SRG` needs an explicit mapping format contract. The existing output named
`intermediateToNamed.srg` and Cleanroom's expected SRG-to-MCP TSRG v1 are not
interchangeable just because both contain the same namespaces. Request or convert
an NFRT result with the required direction and format, and test its header/content.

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
        cleanroomVersion = '0.5.12-alpha'
        mcpMappings = 'de.oceanlabs.mcp:mcp_stable:39-1.12@zip'
    }

    runs {
        client { client() }
        server { server() }
    }
}
```

Exactly one of `forgeVersion`, `cleanroomVersion`, or `mcpVersion` is allowed.
Reject Cleanroom with any Minecraft version other than 1.12.2 and reject a project
toolchain below Java 25 with a direct diagnostic.

Do not add user-facing LWJGL version/binding controls initially. Cleanroom owns the
tested runtime set through its metadata. Overrides would greatly expand the support
matrix and can be added later as an expert escape hatch.

## Implementation sequence

Each step should be a separately green commit.

### Phase 0: establish the Forge baseline

1. Move 1.12.2 tests from `LegacyForgeModDevPluginTest` to a new MCP plugin test.
2. Change `legacytest/forge1122` to use `mcpforge` and `mcpForge`.
3. Update the 1.12.2 documentation and CI fixture.
4. Make unit tests, configuration-cache checks, compile, reobf, and a Forge run
   preparation smoke pass before Cleanroom code is introduced.

### Phase 1: prove NFRT compatibility

Run the current compatible NFRT build directly with the Cleanroom userdev:

```text
--neoforge com.cleanroommc:cleanroom:0.5.12-alpha:userdev
--mcp-mappings de.oceanlabs.mcp:mcp_stable:39-1.12@zip
--repository https://repo.cleanroommc.com/releases
--repository https://repo.cleanroommc.com/snapshots
--repository https://maven.arcseekers.com/releases
--dist joined
```

Verify named classes/sources, named-to-SRG, SRG-to-named, notch-to-SRG, CSV mapping,
and a TSRG v1 SRG-to-MCP result.

If NFRT cannot consume Cleanroom spec 2, extend NFRT's generic userdev parser. Do
not implement a second decompiler/patcher pipeline inside ModDevGradle. This is the
main go/no-go gate.

### Phase 2: introduce the platform seam

1. Add `cleanroomVersion` and mutual-exclusion validation.
2. Add `McpPlatformResolver` and immutable resolved profiles.
3. Move current Forge-specific choices behind `Forge1122PlatformResolver` without
   changing behavior.
4. Replace global `McpToolchainHooks` lookup where practical with the resolved
   profiles passed to workflows.

### Phase 3: Cleanroom artifacts and metadata

1. Add content-filtered Cleanroom releases/snapshots and Arcseekers repositories.
2. Register the Cleanroom component metadata adapter.
3. Resolve userdev/universal/sources/installer from their correct classifiers.
4. Parse arrays and objects with Gson models; never use string splitting.
5. Feed the userdev artifact to NFRT and expose the generated mappings.
6. Add compile and reobf functional tests before adding game launch behavior.

### Phase 4: Java 25, libraries, and run layout

1. Split tools/runtime Java selection and set Cleanroom to 25.
2. Add vanilla conflict exclusions and metadata-driven runtime libraries.
3. Add deterministic OS/arch native selection.
4. Implement the Cleanroom classpath partition and `crl.dev.extrapath`.
5. Add `FORGE_SPEC` and mapping placeholders from structured userdev metadata.
6. Make Gradle and all IDE launch models consume the same prepared runtime result.

### Phase 5: compatibility features

Validate features independently rather than assuming Forge compatibility:

1. project AT and dependency `FMLAT`;
2. Java coremod discovery;
3. JS coremod resource remapping;
4. Mixin AP/refmap and runtime config;
5. multi-source-set and multi-project mod outputs;
6. SRG reobf artifact running under an installed Cleanroom instance.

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
| Classpath | mod output dirs are absent from system classpath and present once in `crl.dev.extrapath` |
| LWJGL | exactly one classifier per native module for each tested OS/arch |
| Conflicts | no LWJGL 2, `netty-all`, old OSHI, or Mojang ICU remains in Cleanroom runtime graph |
| AT | project and dependency ATs affect compiled/runtime classes |
| Mixin | refmap is generated, reobfuscated, packaged, and accepted at runtime |
| Coremod | Java and JS coremod fixtures load where supported |
| Cache | second build is up-to-date/build-cache hit; no host-specific cache poisoning |
| Config cache | compile, reobf, prepare client, and prepare server reuse configuration cache |
| IDEs | IntelliJ plus at least one generated Eclipse/VS Code launch uses Java 25 and the same classpath partition |

Test both the minimum declared Cleanroom version and the latest supported version.
Pin versions in CI; a separate scheduled job may probe the latest release.

## Open experiments

These are blockers or design inputs, not implementation guesses:

1. Can the selected NFRT version consume current Cleanroom spec-2 userdev and its
   timestamped MCP config without a Cleanroom-specific NFRT patch?
2. Which NFRT result is the exact TSRG v1 SRG-to-MCP map consumed by Foundation?
3. Does DevLaunch successfully hand off to `com.cleanroommc.boot.MainClient` and
   `MainServer` on Java 25 when mod outputs are removed from its system classpath?
4. Are Cleanroom LWJGL native jars intentionally self-extracted from the runtime
   classpath, or is an explicit `org.lwjgl.librarypath` needed on any platform?
5. Does Gradle 8.9 remain an acceptable supported host for Java 25 toolchains, or
   should Cleanroom mode require a newer Gradle while the rest of MDG does not?
6. Which older Cleanroom release is the minimum worth supporting under the current
   artifact schema?

The local Gradle 8.9 wrapper detects and can select installed Java 25 toolchains,
but that alone is not a compatibility guarantee. The client/server smoke decides.

## Explicit non-goals

- No copied Unimined inheritance tree.
- No copied RFG ForgeGradle 2 launcher hacks.
- No parallel Cleanroom decompile/remap implementation inside ModDevGradle.
- No global repository mutation or unconditional `mavenLocal()`.
- No host-OS decisions hidden inside cacheable transforms without normalized inputs.
- No claim of support based only on `build`; actual client/server bootstrap is required.
