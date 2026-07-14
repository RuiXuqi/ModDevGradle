package net.neoforged.moddevgradle.mcpforge.internal;

import java.util.ArrayList;
import org.gradle.api.InvalidUserCodeException;
import org.jetbrains.annotations.Nullable;

final class McpPlatformResolver {
    ResolvedMcpPlatform resolve(McpPlatformRequest request) {
        var selected = new ArrayList<Selection>(Selector.values().length);
        for (var selector : Selector.values()) {
            var version = selector.version(request);
            if (version != null) {
                selected.add(new Selection(selector, version));
            }
        }

        if (selected.isEmpty()) {
            throw new InvalidUserCodeException(
                    "Exactly one of neoForgeVersion, forgeVersion, cleanroomVersion, or mcpVersion must be specified.");
        }
        if (selected.size() > 1) {
            throw new InvalidUserCodeException(
                    "Platform versions are mutually exclusive; found: "
                            + String.join(", ", selected.stream().map(Selection::fieldName).toList()) + ".");
        }

        var selection = selected.get(0);
        if (selection.version().isBlank()) {
            throw new InvalidUserCodeException(selection.fieldName() + " must not be blank.");
        }

        return selection.selector().adapter.resolve(selection.version(), request.mcpMappings());
    }

    private enum Selector {
        NEOFORGE("neoForgeVersion", new ForgeMcpPlatformAdapter(
                ResolvedMcpPlatform.Kind.NEOFORGE, "net.neoforged")) {
            @Override
            @Nullable
            String version(McpPlatformRequest request) {
                return request.neoForgeVersion();
            }
        },
        FORGE("forgeVersion", new ForgeMcpPlatformAdapter(
                ResolvedMcpPlatform.Kind.FORGE, "net.minecraftforge")) {
            @Override
            @Nullable
            String version(McpPlatformRequest request) {
                return request.forgeVersion();
            }
        },
        CLEANROOM("cleanroomVersion", new Cleanroom1122PlatformAdapter()) {
            @Override
            @Nullable
            String version(McpPlatformRequest request) {
                return request.cleanroomVersion();
            }
        },
        VANILLA_MCP("mcpVersion", new VanillaMcpPlatformAdapter()) {
            @Override
            @Nullable
            String version(McpPlatformRequest request) {
                return request.mcpVersion();
            }
        };

        private final String fieldName;
        private final McpPlatformAdapter adapter;

        Selector(String fieldName, McpPlatformAdapter adapter) {
            this.fieldName = fieldName;
            this.adapter = adapter;
        }

        abstract @Nullable String version(McpPlatformRequest request);
    }

    private record Selection(Selector selector, String version) {
        String fieldName() {
            return selector.fieldName;
        }
    }
}
