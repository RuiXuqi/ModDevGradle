package net.neoforged.moddevgradle.mcpforge.internal;

import java.util.ArrayList;
import java.util.List;
import javax.inject.Inject;
import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.provider.MapProperty;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.InputFile;
import org.gradle.api.tasks.InputFiles;
import org.gradle.api.tasks.Optional;
import org.gradle.api.tasks.OutputFile;
import org.gradle.api.tasks.PathSensitive;
import org.gradle.api.tasks.PathSensitivity;
import org.gradle.process.CommandLineArgumentProvider;
import org.jetbrains.annotations.ApiStatus;

/**
 * Supplies the Mixin annotation processor with MixinGradle's {@code -A} argument surface, driven by SRG mappings.
 */
@ApiStatus.Internal
public abstract class McpForgeMixinCompilerArgs implements CommandLineArgumentProvider {
    @Inject
    public McpForgeMixinCompilerArgs() {}

    @OutputFile
    public abstract RegularFileProperty getOutMappings();

    @OutputFile
    public abstract RegularFileProperty getRefmap();

    @InputFile
    @PathSensitive(PathSensitivity.NAME_ONLY)
    public abstract RegularFileProperty getInMappings();

    @InputFiles
    @PathSensitive(PathSensitivity.NONE)
    public abstract ConfigurableFileCollection getExtraMappings();

    @Input
    @Optional
    public abstract Property<String> getDefaultObfuscationEnv();

    @Input
    @Optional
    public abstract Property<Boolean> getQuiet();

    @Input
    @Optional
    public abstract Property<Boolean> getShowMessageTypes();

    @Input
    @Optional
    public abstract Property<Boolean> getDisableTargetValidator();

    @Input
    @Optional
    public abstract Property<Boolean> getDisableTargetExport();

    @Input
    @Optional
    public abstract Property<Boolean> getDisableOverwriteChecker();

    @Input
    @Optional
    public abstract Property<String> getOverwriteErrorLevel();

    @Input
    @Optional
    public abstract MapProperty<String, String> getTokens();

    @Input
    @Optional
    public abstract MapProperty<String, String> getMessages();

    @Override
    public Iterable<String> asArguments() {
        var args = new ArrayList<String>();
        args.add("-AreobfSrgFile=" + getInMappings().get().getAsFile().getAbsolutePath());
        args.add("-AoutSrgFile=" + getOutMappings().get().getAsFile().getAbsolutePath());
        args.add("-AoutRefMapFile=" + getRefmap().get().getAsFile().getAbsolutePath());
        args.add("-AdefaultObfuscationEnv=" + getDefaultObfuscationEnv().getOrElse("searge"));

        addFlag(args, getQuiet(), "-Aquiet=true");
        addFlag(args, getShowMessageTypes(), "-AshowMessageTypes=true");
        addFlag(args, getDisableTargetValidator(), "-AdisableTargetValidator=true");
        addFlag(args, getDisableTargetExport(), "-AdisableTargetExport=true");
        addFlag(args, getDisableOverwriteChecker(), "-AdisableOverwriteChecker=true");

        if (getOverwriteErrorLevel().isPresent()) {
            args.add("-AoverwriteErrorLevel=" + getOverwriteErrorLevel().get());
        }

        if (!getExtraMappings().getFiles().isEmpty()) {
            var sb = new StringBuilder();
            for (var file : getExtraMappings().getFiles()) {
                if (sb.length() > 0) sb.append(",");
                sb.append(file.getAbsolutePath());
            }
            args.add("-AreobfSrgFiles=" + sb);
        }

        if (getTokens().isPresent() && !getTokens().get().isEmpty()) {
            var sb = new StringBuilder();
            for (var entry : getTokens().get().entrySet()) {
                if (sb.length() > 0) sb.append(";");
                sb.append(entry.getKey()).append("=").append(entry.getValue());
            }
            args.add("-Atokens=" + sb);
        }

        if (getMessages().isPresent()) {
            for (var entry : getMessages().get().entrySet()) {
                if (entry.getKey().matches("^[A-Z]+[A-Z_]+$") && entry.getValue().matches("^(note|warning|error|disabled)$")) {
                    args.add("-AMSG_" + entry.getKey() + "=" + entry.getValue());
                }
            }
        }

        return args;
    }

    private static void addFlag(List<String> args, Property<Boolean> flag, String arg) {
        if (flag.isPresent() && flag.get()) {
            args.add(arg);
        }
    }
}
