package net.neoforged.moddevgradle.mcpforge.internal;

import org.jetbrains.annotations.Nullable;

interface McpPlatformAdapter {
    ResolvedMcpPlatform resolve(String version, @Nullable String mcpMappings);
}
