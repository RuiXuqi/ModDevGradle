package net.neoforged.moddevgradle.mcpforge.internal;

import java.io.File;
import java.io.IOException;
import org.jetbrains.annotations.Nullable;

/** The coremod class an artifact declares through the {@code FMLCorePlugin} manifest attribute. */
final class CoremodDeclaration {
    private CoremodDeclaration() {}

    /** The declared coremod class, or {@code null} if the artifact declares none. */
    static @Nullable String declaredBy(File file) {
        try {
            var attributes = ModDependencyManifest.mainAttributes(file);
            if (attributes == null) {
                return null;
            }
            var corePlugin = attributes.getValue("FMLCorePlugin");
            return corePlugin == null || corePlugin.isBlank() ? null : corePlugin.trim();
        } catch (IOException | RuntimeException e) {
            throw ModDependencyManifest.unreadable(file, e);
        }
    }
}
