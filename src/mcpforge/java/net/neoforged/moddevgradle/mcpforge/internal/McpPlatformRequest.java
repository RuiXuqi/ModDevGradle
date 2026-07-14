package net.neoforged.moddevgradle.mcpforge.internal;

import org.jetbrains.annotations.Nullable;

record McpPlatformRequest(
        @Nullable String neoForgeVersion,
        @Nullable String forgeVersion,
        @Nullable String cleanroomVersion,
        @Nullable String mcpVersion,
        @Nullable String mcpMappings) {}
