package tj.patternhatch.compat;

import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.metatileentity.MetaTileEntityHolder;
import mcjty.theoneprobe.api.IProbeHitData;
import mcjty.theoneprobe.api.IProbeInfo;
import mcjty.theoneprobe.api.IProbeInfoProvider;
import mcjty.theoneprobe.api.ProbeMode;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.resources.I18n;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;
import tj.patternhatch.api.IPatternHatch;
import tj.patternhatch.machine.PatternMachineLogic;

/**
 * The One Probe 支持：悬停样板仓时直接显示运行状态与缓存概况，
 * 不用打开 GUI 就知道它在不在跑、卡没卡。
 */
public class PatternHatchProbeProvider implements IProbeInfoProvider {

    @Override
    public String getID() {
        return "patternhatch:probe";
    }

    @Override
    public void addProbeInfo(ProbeMode mode, IProbeInfo probeInfo, EntityPlayer player,
                             World world, IBlockState state, IProbeHitData data) {
        if (world == null || data == null || probeInfo == null) {
            return;
        }
        TileEntity tile = world.getTileEntity(data.getPos());
        if (!(tile instanceof MetaTileEntityHolder)) {
            return;
        }
        MetaTileEntity mte = ((MetaTileEntityHolder) tile).getMetaTileEntity();
        if (!(mte instanceof IPatternHatch)) {
            return;
        }
        IPatternHatch hatch = (IPatternHatch) mte;

        // 探针信息在客户端线程构建，同进程的服务端可能正在写这些静态表，容错处理
        try {
            int active = PatternMachineLogic.getActiveSlotIndex(hatch);
            int cached = PatternMachineLogic.countCachedSlots(hatch);

            if (active >= 0) {
                probeInfo.text(I18n.format("patternhatch.gui.status.running", String.valueOf(active + 1)));
            } else if (cached > 0) {
                probeInfo.text(I18n.format("patternhatch.gui.status.idleCached", String.valueOf(cached)));
            } else {
                probeInfo.text(I18n.format("patternhatch.gui.status.idle"));
            }
            probeInfo.text(I18n.format("patternhatch.gui.status.cached", String.valueOf(cached)));
        } catch (Throwable ignored) {
            // 探针信息是纯显示，出错就什么都不显示，绝不能影响渲染
        }
    }
}
