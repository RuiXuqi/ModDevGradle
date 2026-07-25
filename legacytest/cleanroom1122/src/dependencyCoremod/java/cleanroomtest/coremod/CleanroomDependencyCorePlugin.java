package cleanroomtest.coremod;

import java.util.Map;
import net.minecraftforge.fml.relauncher.IFMLLoadingPlugin;

@IFMLLoadingPlugin.Name("CleanroomDependencyCoremodSmoke")
@IFMLLoadingPlugin.MCVersion("1.12.2")
@IFMLLoadingPlugin.TransformerExclusions("cleanroomtest.coremod")
public final class CleanroomDependencyCorePlugin implements IFMLLoadingPlugin {
    @Override
    public String[] getASMTransformerClass() {
        return null;
    }

    @Override
    public String getModContainerClass() {
        return null;
    }

    @Override
    public String getSetupClass() {
        return null;
    }

    @Override
    public void injectData(Map<String, Object> data) {
        System.out.println("CLEANROOM_DEPENDENCY_COREMOD_SMOKE_OK");
    }

    @Override
    public String getAccessTransformerClass() {
        return null;
    }
}
