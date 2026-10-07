package net.neoforged.moddevgradle.mcpforge.internal;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import javax.inject.Inject;
import net.neoforged.moddevgradle.legacyforge.tasks.RemapOperation;
import org.gradle.api.GradleException;
import org.gradle.api.artifacts.transform.InputArtifact;
import org.gradle.api.artifacts.transform.TransformAction;
import org.gradle.api.artifacts.transform.TransformOutputs;
import org.gradle.api.artifacts.transform.TransformParameters;
import org.gradle.api.file.FileSystemLocation;
import org.gradle.api.provider.Provider;
import org.gradle.api.provider.SetProperty;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.Nested;
import org.gradle.api.tasks.PathSensitive;
import org.gradle.api.tasks.PathSensitivity;
import org.gradle.process.ExecOperations;
import org.jetbrains.annotations.ApiStatus;

@ApiStatus.Internal
public abstract class RemappingTransform implements TransformAction<RemappingTransform.Parameters> {
    @InputArtifact
    @PathSensitive(PathSensitivity.NONE)
    public abstract Provider<FileSystemLocation> getInputArtifact();

    @Inject
    protected abstract ExecOperations getExecOperations();

    @Inject
    public RemappingTransform() {}

    @Override
    public void transform(TransformOutputs outputs) {
        var inputFile = getInputArtifact().get().getAsFile();
        // The file may not yet exist if IntelliJ requests it during indexing.
        if (!inputFile.exists()) return;

        try {
            var mappedSourceNames = MappedSourceNames.forMappingFiles(
                    getParameters().getRemapOperation().getMappings().getFiles());
            var scan = ModJarRemapScan.of(inputFile, mappedSourceNames);
            var declaredProvider = getParameters().getMixinProviderFileNames().get().contains(inputFile.getName());
            var stripMixin = scan.containsSpongePowered()
                    && !declaredProvider
                    && !scan.dedicatedSpongePoweredProvider();

            if (!scan.needsRemap() && !stripMixin) {
                outputs.file(inputFile);
                return;
            }
            var mappedFile = outputs.file(inputFile.getName());
            if (scan.needsRemap()) {
                getParameters().getRemapOperation().execute(getExecOperations(), inputFile, mappedFile);
            } else {
                Files.copy(inputFile.toPath(), mappedFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
            // Strip bundled org.spongepowered.asm.* from non-provider jars. A bundler like VoxelMap ships a FULL old
            // Mixin (incl. tweaker, so content detection can't tell it from a real provider); only the user-declared
            // provider (mixinProvider DSL) is exempt. Without stripping, the old @Inject (no `order` member) shadows
            // MixinBooter 10.7's on the compile classpath.
            if (stripMixin) {
                MixinJarUtils.stripSpongePowered(mappedFile);
            }
        } catch (IOException e) {
            throw new GradleException("Failed to remap dependency " + inputFile.getName() + " to MCP names.", e);
        }
    }

    public interface Parameters extends TransformParameters {
        @Nested
        RemapOperation getRemapOperation();

        /**
         * File names of the jars declared via {@code mixinProvider}, which are exempt from the sponge-strip. Names
         * rather than the files themselves: the name is all the decision looks at, so a provider jar's content changing
         * must not invalidate the remapping of every mod on the classpath, and the cache key has to cover the names the
         * comparison actually uses.
         */
        @Input
        SetProperty<String> getMixinProviderFileNames();
    }
}
