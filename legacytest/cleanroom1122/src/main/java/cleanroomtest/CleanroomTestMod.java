package cleanroomtest;

import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLPreInitializationEvent;

@Mod(modid = CleanroomTestMod.MOD_ID, name = "Cleanroom 1.12.2 Smoke Test", version = "1.0.0")
public class CleanroomTestMod {
    public static final String MOD_ID = "cleanroomtest";

    public static Block namedBlockReference() {
        return Blocks.STONE;
    }

    public static int projectAccessTransformerReference(ItemStack stack) {
        return stack.stackSize;
    }

    public static int dependencyAccessTransformerReference(ItemStack stack) {
        return stack.animationsToGo;
    }

    public static Block builtInAccessTransformerReference(Block block, float hardness) {
        return block.setHardness(hardness);
    }

    @Mod.EventHandler
    public void preInitialize(FMLPreInitializationEvent event) {
        var stack = new ItemStack(Blocks.STONE);
        if (projectAccessTransformerReference(stack) != 1 || dependencyAccessTransformerReference(stack) != 0) {
            throw new IllegalStateException("Cleanroom access transformers were not applied");
        }
        System.out.println("CLEANROOM_AT_SMOKE_OK");
        if (System.getProperty("crl.dev.extrapath") != null) {
            verifyDevelopmentOutput(
                    "cleanroomtest.multisource.MultiSourceProbe",
                    "cleanroomtest/multi-source.marker",
                    "CLEANROOM_MULTI_SOURCE_SET_SMOKE_OK");
            verifyDevelopmentOutput(
                    "cleanroomtest.companion.CompanionProbe",
                    "cleanroomtest/companion.marker",
                    "CLEANROOM_MULTI_PROJECT_SMOKE_OK");
        }
    }

    private static void verifyDevelopmentOutput(String className, String resourceName, String marker) {
        try {
            var probeClass = Class.forName(className);
            if (!"ok".equals(probeClass.getMethod("value").invoke(null))) {
                throw new IllegalStateException("Unexpected Cleanroom development probe value for " + className);
            }
            try (var resource = probeClass.getClassLoader().getResourceAsStream(resourceName)) {
                if (resource == null) {
                    throw new IllegalStateException("Missing Cleanroom development resource " + resourceName);
                }
            }
            System.out.println(marker);
        } catch (ReflectiveOperationException | java.io.IOException e) {
            throw new IllegalStateException("Could not load Cleanroom development output " + className, e);
        }
    }
}
