package tj.patternhatch.gui;

import gregtech.api.gui.Widget;
import gregtech.api.util.Position;
import gregtech.api.util.Size;
import net.minecraft.network.PacketBuffer;

import java.util.function.IntSupplier;

/**
 * 不可见的状态同步控件：服务端每 tick 读一次活动槽下标，变化时推给客户端，
 * 写进共享的 {@link HatchSlotState}，供 {@link PatternSlotWidget} 高亮显示。
 * <p>
 * 与 {@link SyncedTextWidget} 使用同一套 GT 同步机制（writeUpdateInfo / readUpdateInfo）。
 */
public class HatchStateWidget extends Widget {

    private final HatchSlotState state;
    private final IntSupplier activeSlotSupplier;
    private int lastActive = Integer.MIN_VALUE;

    public HatchStateWidget(int x, int y, HatchSlotState state, IntSupplier activeSlotSupplier) {
        super(new Position(x, y), new Size(1, 1));
        this.state = state;
        this.activeSlotSupplier = activeSlotSupplier;
    }

    @Override
    public void detectAndSendChanges() {
        super.detectAndSendChanges();
        int active = activeSlotSupplier.getAsInt();
        if (active != lastActive) {
            lastActive = active;
            state.activeSlot = active;
            writeUpdateInfo(1, buffer -> buffer.writeInt(active));
        }
    }

    @Override
    public void readUpdateInfo(int id, PacketBuffer buffer) {
        super.readUpdateInfo(id, buffer);
        if (id == 1) {
            state.activeSlot = buffer.readInt();
        }
    }
}
