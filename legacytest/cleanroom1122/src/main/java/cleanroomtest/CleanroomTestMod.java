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
    }
}
