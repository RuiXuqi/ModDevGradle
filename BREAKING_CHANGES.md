This document describes the breaking changes made across major versions of ModDevGradle.
For a full list of changes, and in which versions they were introduced,
please refer to the changelog, which can be found on the [project page](https://projects.neoforged.net/neoforged/moddevgradle).

## ModDevGradle 2
The breaking changes in this major version should not affect most projects.
Nonetheless, every single breaking change is documented here, along with a suggested fix.

- Modding now needs to be enabled before dependencies are made available, and the NeoForge/NeoForm versions will
  be fixed at the point in time when modding is enabled. Setting `neoForge.version` or `neoForge.neoFormVersion` will
  enable modding when those properties are set. For more advanced use cases, the `neoForge.enable { ... }` block can
  be used, i.e. to not enable modding for the `main` source set. You can only enable modding once for one version
  of NeoForge/NeoForm per project.
- Changes to access transformer and interface injection data publishing.
  - `accessTransformers.publish` and `interfaceInjectionData.publish` syntax was changed.
  - `accessTransformers.published` and `interfaceInjectionData.published` were removed.
  - This publishing feature was broken in ModDevGradle 1, and these changes were made to fix it.
  - To fix: Refer to the [README](README.md#publication-of-access-transformers) for documentation of the new syntax.
- Parchment: Specifying only the Minecraft version or only the mapping version will now fail.
  - This is meant to catch usage mistakes.
- Run `beforeTask`s do not run on IDE project sync anymore.
  - To run a task on sync, use `neoForge.ideSyncTask <task>`.
- Removal of `dependency` and `extendsFrom` inside the `neoForge.mods {}` block.
  - These functions generally do not work, and were removed to reduce confusion.
  - `sourceSet <sourceSet>` should be used instead. If this is not sufficient, please open an issue.
- `mods` cannot contain the same source set multiple times.
  - This is meant to catch usage mistakes.
- The `mods` set in runs was renamed to `loadedMods` to solve the name clash with `mods` in the `neoForge` block. This makes it easier to define which mods should be loaded. Available mods can now be referred to using `mods.<name>` instead of `neoForge.mods.<name>`.
  - Example fix:
```diff
  neoForge {
      runs {
          client {
              /* ... */
-             mods = [neoForge.mods.mod1, neoForge.mods.mod2]
+             loadedMods = [mods.mod1, mods.mod2]
          }
      }
  }
```
- The `neoFormRuntime` property on the `neoForge` extension has been moved to the top-level. This should only affect advanced users. This was done in an effort to make the NFRT-specific tasks in MDG more reusable by projects not making use of a generic mod development environment. The `additionalResults` property moved to `neoForge.additionalMinecraftArtifacts` since it is more sensible to apply this only to MDGs `createMinecraftArtifacts` task rather than all NFRT tasks including user-created ones.
  - To fix, move your NFRT settings block to the project, and move `additionalResults` to `additionalMinecraftArtifacts` in the `neoForge` extension.
- The `idea` plugin is only applied when syncing with IntelliJ.
  - If you want to use the `idea {  }` block in your build script, add the `idea` plugin explicitly.
- `net.neoforged.moddev.mcpforge` does not add `org.ow2.asm:asm-debug-all:5.2`, `com.google.guava:guava:32.1.2-jre`
  and `com.google.code.gson:gson:2.8.9` to the annotation processor path. Whether the Mixin annotation processor needs
  those helpers depends on which processor artifact the build uses, which the plugin cannot detect reliably.
  - To fix: if you use the unshaded `org.spongepowered:mixin` jar as your annotation processor, declare the three
    dependencies yourself next to it. Builds using a shaded processor artifact (for example
    `org.spongepowered:mixin:<version>:processor`) or a modern fork such as `com.cleanroommc:sponge-mixin` need no
    change. See [LEGACY.md](LEGACY.md#mixins).
- The `mixin` block of `net.neoforged.moddev.mcpforge` no longer has the `debugProperties`, `envProperties`,
  `checksProperties`, `hotSwap`, `dumpTargetOnFailure`, `ignoreConstraints` and `initialiserInjectionMode` properties.
  Nothing ever read them: setting one changed neither the annotation processor arguments nor the runs, so they only
  looked like they worked.
  - To fix: these are Mixin's own runtime options, so set them as system properties on the runs that need them, i.e.
    `runs { client { systemProperty 'mixin.debug.verbose', 'true' } }`.
- NeoFormRuntime is resolved from `io.github.ruixuqi:neoform-runtime` instead of `net.neoforged:neoform-runtime`, and
  the default version is `2.0.52-legacy` instead of `2.0.18`. The MCP toolchain needs NFRT options that upstream NFRT
  does not have yet (`--mcp-mappings` and the legacy MCP mapping result IDs), and the extension is shared by all three
  plugins, so this affects NeoForge and legacy Forge projects as well. Expect NFRT's cache to be rebuilt once.
  - To fix: nothing, in the normal case. To go back to upstream NFRT, set `neoFormRuntime.module` (Gradle property
    `neoForge.neoFormRuntime.module`) to `net.neoforged:neoform-runtime` and pin `neoFormRuntime.version`. The
    `net.neoforged.moddev.mcpforge` plugin does not work on upstream NFRT.
- The VS Code run configurations are now named `<project> - <run>` and grouped by project, because a multi-project
  build shares one `.vscode/launch.json` and same-named runs used to overwrite each other. This applies to all three
  plugins, so existing entries are renamed on the next sync.
  - To fix: update anything that references the old names, such as a `preLaunchTask` in `tasks.json`; the launch
    configurations themselves need no change.
- Minecraft 1.16.x and older now receive the Log4j 2.10-era system property `log4j.configurationFile` (and the
  matching XML) instead of `log4j2.configurationFile`, which those Log4j versions do not read. This fixes logging on
  those versions, but anything that scripted against the old property or file name has to follow along. The legacy
  Forge plugin's documented range (1.17 to 1.20.1) is unaffected.
  - To fix: reference `log4j.configurationFile` and the new XML where you referenced the old ones.
