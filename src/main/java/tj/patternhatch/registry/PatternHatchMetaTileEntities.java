package tj.patternhatch.registry;

import gregtech.api.GregTechAPI;
import gregtech.api.metatileentity.MetaTileEntity;
import net.minecraft.util.ResourceLocation;
import tj.patternhatch.TJPatternHatchMod;
import tj.patternhatch.metatile.MetaTileEntityPatternHatch;

public final class PatternHatchMetaTileEntities {

    /**
     * addon 用高位 id：注册表上限 32767，GT/GCYL 已用到 32000，取 32766 避免冲突。
     */
    private static final int META_ID = 32766;

    private static final ResourceLocation ID =
            new ResourceLocation(TJPatternHatchMod.MODID, "pattern_hatch");

    public static MetaTileEntityPatternHatch PATTERN_HATCH;

    private PatternHatchMetaTileEntities() {
    }

    public static void init() {
        // tier 5 = IV（GTCEu 电压等级索引：0 ULV ... 5 IV ... 6 LuV ...）
        MetaTileEntityPatternHatch mte = new MetaTileEntityPatternHatch(ID, 5);

        // 官方 GTCEu 2.8.x 没有 GregTechAPI.registerMetaTileEntity(int, MetaTileEntity)，
        // 改为向 MTE_REGISTRY 显式注册（id + 资源位置 + 实例）。
        GregTechAPI.MTE_REGISTRY.register(META_ID, mte.metaTileEntityId, (MetaTileEntity) mte);
        PATTERN_HATCH = mte;
    }
}
