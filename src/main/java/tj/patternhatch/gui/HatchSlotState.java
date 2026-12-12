package tj.patternhatch.gui;

/**
 * 同一个 GUI 里共享的样板仓状态。
 * 由 {@link HatchStateWidget} 从服务端同步下来，供各控件读取。
 */
public final class HatchSlotState {

    /** 当前正在执行的样板槽下标，-1 表示没有活动槽。 */
    public int activeSlot = -1;

    public boolean isActive(int slot) {
        return activeSlot == slot;
    }
}
