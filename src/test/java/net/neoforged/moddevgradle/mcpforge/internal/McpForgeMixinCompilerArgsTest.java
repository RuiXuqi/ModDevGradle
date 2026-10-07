package net.neoforged.moddevgradle.mcpforge.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import org.gradle.testfixtures.ProjectBuilder;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class McpForgeMixinCompilerArgsTest {
    @TempDir
    Path tempDir;

    @Test
    void usesTheMcpSrgAnnotationProcessorContract() {
        var project = ProjectBuilder.builder().withProjectDir(tempDir.toFile()).build();
        var args = project.getObjects().newInstance(McpForgeMixinCompilerArgs.class);
        var input = tempDir.resolve("named-to-srg.srg").toFile();
        var output = tempDir.resolve("mixin-output.srg").toFile();
        var refmap = tempDir.resolve("mixin.refmap.json").toFile();
        var extra = tempDir.resolve("extra.srg").toFile();
        args.getInMappings().set(input);
        args.getOutMappings().set(output);
        args.getRefmap().set(refmap);
        args.getExtraMappings().from(extra);

        assertThat(args.asArguments())
                .contains(
                        "-AreobfSrgFile=" + input.getAbsolutePath(),
                        "-AoutSrgFile=" + output.getAbsolutePath(),
                        "-AoutRefMapFile=" + refmap.getAbsolutePath(),
                        "-AdefaultObfuscationEnv=searge",
                        "-AreobfSrgFiles=" + extra.getAbsolutePath())
                .noneMatch(argument -> argument.startsWith("-AreobfTsrgFiles="));
    }
}
