package cleanroomtest.coremod;

import net.minecraft.launchwrapper.IClassTransformer;

public final class CleanroomCoreTransformer implements IClassTransformer {
    public CleanroomCoreTransformer() {
        System.out.println("CLEANROOM_JAVA_COREMOD_TRANSFORMER_OK");
    }

    @Override
    public byte[] transform(String name, String transformedName, byte[] basicClass) {
        return basicClass;
    }
}
