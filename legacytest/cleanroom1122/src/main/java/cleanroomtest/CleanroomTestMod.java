package cleanroomtest;

import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraftforge.fml.common.Mod;

@Mod(modid = CleanroomTestMod.MOD_ID, name = "Cleanroom 1.12.2 Smoke Test", version = "1.0.0")
public class CleanroomTestMod {
    public static final String MOD_ID = "cleanroomtest";

    public static Block namedBlockReference() {
        return Blocks.STONE;
    }
}
