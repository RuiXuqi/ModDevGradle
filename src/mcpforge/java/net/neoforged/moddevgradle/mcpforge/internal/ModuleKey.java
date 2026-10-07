package net.neoforged.moddevgradle.mcpforge.internal;

/**
 * A Maven module, without the version and classifier that tell its artifacts apart.
 *
 * @param group Maven group of the module.
 * @param name  Maven name of the module.
 */
record ModuleKey(String group, String name) {
    static ModuleKey of(CleanroomMetadata.Artifact artifact) {
        return new ModuleKey(artifact.group(), artifact.name());
    }
}
