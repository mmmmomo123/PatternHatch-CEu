package tj.patternhatch.compat;

import mcjty.theoneprobe.TheOneProbe;
import net.minecraftforge.fml.common.Optional;

/**
 * The One Probe 的可选集成入口。
 * 只有在 {@code Loader.isModLoaded("theoneprobe")} 为真时才会被加载，
 * 因此没装探针时不会有任何类加载问题。
 */
public final class TopCompat {

    private TopCompat() {
    }

    @Optional.Method(modid = "theoneprobe")
    public static void register() {
        if (TheOneProbe.theOneProbeImp == null) {
            return;
        }
        TheOneProbe.theOneProbeImp.registerProvider(new PatternHatchProbeProvider());
    }
}
