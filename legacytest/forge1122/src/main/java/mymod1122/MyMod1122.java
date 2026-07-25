package mymod1122;

import net.minecraft.block.Block;
import net.minecraft.item.ItemStack;
import net.minecraftforge.fml.common.Mod;

@Mod(modid = MyMod1122.MOD_ID, name = "Legacy 1.12.2 Smoke Test", version = "1.0.0")
public class MyMod1122 {
    public static final String MOD_ID = "mymod1122";

    public static int projectAccessTransformerReference(ItemStack stack) {
        return stack.stackSize;
    }

    public static int dependencyAccessTransformerReference(ItemStack stack) {
        return stack.animationsToGo;
    }

    public static Block builtInAccessTransformerReference(Block block, float hardness) {
        return block.setHardness(hardness);
    }
}
