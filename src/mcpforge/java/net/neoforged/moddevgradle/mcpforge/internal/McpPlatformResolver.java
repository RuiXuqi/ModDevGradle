package net.neoforged.moddevgradle.mcpforge.internal;

import java.util.ArrayList;
import java.util.List;
import org.gradle.api.InvalidUserCodeException;
import org.jetbrains.annotations.Nullable;

final class McpPlatformResolver {
    // The order of this list is the order the platform properties appear in the two error messages below.
    private static final List<PlatformCandidate> CANDIDATES = List.of(
            new PlatformCandidate("neoForgeVersion", McpPlatformRequest::neoForgeVersion,
                    new ForgeMcpPlatformAdapter(ResolvedMcpPlatform.Kind.NEOFORGE, "net.neoforged")),
            new PlatformCandidate("forgeVersion", McpPlatformRequest::forgeVersion,
                    new ForgeMcpPlatformAdapter(ResolvedMcpPlatform.Kind.FORGE, "net.minecraftforge")),
            new PlatformCandidate("cleanroomVersion", McpPlatformRequest::cleanroomVersion,
                    new Cleanroom1122PlatformAdapter()),
            new PlatformCandidate("mcpVersion", McpPlatformRequest::mcpVersion,
                    new VanillaMcpPlatformAdapter()));

    ResolvedMcpPlatform resolve(McpPlatformRequest request) {
        var selected = new ArrayList<Selection>(CANDIDATES.size());
        for (var candidate : CANDIDATES) {
            var version = candidate.requestedVersion().read(request);
            if (version != null) {
                selected.add(new Selection(candidate, version));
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

        return selection.candidate().adapter().resolve(selection.version(), request.mcpMappings());
    }

    /** Reads the version of one platform out of the request. */
    @FunctionalInterface
    private interface RequestedVersion {
        @Nullable
        String read(McpPlatformRequest request);
    }

    /**
     * One platform the user can select, and how it is selected.
     *
     * @param fieldName        Name of the DSL property, spelled the way the error messages quote it.
     * @param requestedVersion Version the user set on that property, or {@code null} if they did not set it.
     * @param adapter          Builds the resolved platform from that version.
     */
    private record PlatformCandidate(
            String fieldName,
            RequestedVersion requestedVersion,
            McpPlatformAdapter adapter) {}

    private record Selection(PlatformCandidate candidate, String version) {
        String fieldName() {
            return candidate.fieldName();
        }
    }
}
