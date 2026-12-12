package tj.patternhatch.gui;

import appeng.items.misc.ItemEncodedPattern;
import gregtech.api.gui.IRenderContext;
import gregtech.api.gui.resources.TextureArea;
import gregtech.api.gui.widgets.SlotWidget;
import gregtech.api.util.Position;
import gregtech.api.util.Size;
import net.minecraft.client.resources.I18n;
import net.minecraft.item.ItemStack;
import net.minecraftforge.items.IItemHandler;

import java.util.ArrayList;
import java.util.List;

/** 样板槽：只允许放入 AE2 已编码的样板（空槽可放），并对活动槽做高亮。 */
public class PatternSlotWidget extends SlotWidget {

    private static final TextureArea PATTERN_SLOT_BG =
            TextureArea.fullImage("textures/gui/overlay_slot/pattern_me.png");

    /** 活动槽高亮色 */
    private static final int ACTIVE_COLOR = 0xFFFFC845;

    private final int slotIndex;
    private final HatchSlotState slotState;

    public PatternSlotWidget(IItemHandler itemHandler, int slotIndex, int xPosition, int yPosition,
                             HatchSlotState slotState) {
        super(itemHandler, slotIndex, xPosition, yPosition, true, true);
        setBackgroundTexture(PATTERN_SLOT_BG);
        this.slotIndex = slotIndex;
        this.slotState = slotState;
    }

    @Override
    public boolean canPutStack(ItemStack stack) {
        return stack.isEmpty() || stack.getItem() instanceof ItemEncodedPattern;
    }

    @Override
    public void drawInBackground(int mouseX, int mouseY, float partialTicks, IRenderContext renderContext) {
        super.drawInBackground(mouseX, mouseY, partialTicks, renderContext);
        Position pos = getPosition();
        Size size = getSize();
        int x = pos.x;
        int y = pos.y;
        int x2 = pos.x + size.width;
        int y2 = pos.y + size.height;
        // 空槽压暗：槽位底图是装饰性图标，不压暗会看起来像每个槽都放了样板
        if (slotReference == null || slotReference.getStack().isEmpty()) {
            net.minecraft.client.gui.Gui.drawRect(x + 1, y + 1, x2 - 1, y2 - 1, 0x99000000);
        }
        if (slotState == null || !slotState.isActive(slotIndex)) {
            return;
        }
        // 1px 金色边框，表示这是当前正在执行的样板槽
        net.minecraft.client.gui.Gui.drawRect(x, y - 1, x2, y, ACTIVE_COLOR);
        net.minecraft.client.gui.Gui.drawRect(x, y2, x2, y2 + 1, ACTIVE_COLOR);
        net.minecraft.client.gui.Gui.drawRect(x - 1, y, x, y2, ACTIVE_COLOR);
        net.minecraft.client.gui.Gui.drawRect(x2, y, x2 + 1, y2, ACTIVE_COLOR);
    }

    @Override
    public void drawInForeground(int mouseX, int mouseY) {
        super.drawInForeground(mouseX, mouseY);
        if (slotState == null || !isMouseOverElement(mouseX, mouseY)) {
            return;
        }
        // 手动绘制 tooltip：不依赖 GT 的 drawHoveringText（它对 null ItemStack 的处理不确定）
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getMinecraft();
        net.minecraft.client.gui.FontRenderer font = mc.fontRenderer;
        String line1 = I18n.format("patternhatch.gui.slot", String.valueOf(slotIndex + 1));
        String line2 = I18n.format(slotState.isActive(slotIndex)
                ? "patternhatch.gui.state.running"
                : "patternhatch.gui.state.idle");
        int w = Math.max(font.getStringWidth(line1), font.getStringWidth(line2)) + 6;
        int h = 2 * 10 + 2;
        // 靠右/靠上的槽会把 tooltip 顶出 GUI，钳制到 280x236 内
        int tx = Math.min(mouseX + 10, 280 - w - 2);
        int ty = Math.max(2, mouseY - 4);
        net.minecraft.client.gui.Gui.drawRect(tx - 2, ty - 3, tx + w, ty + h - 3, 0xF0100010);
        font.drawStringWithShadow(line1, tx, ty, 0xFFFFFFFF);
        font.drawStringWithShadow(line2, tx, ty + 10,
                slotState.isActive(slotIndex) ? 0xFFFFC845 : 0xFFA0A0B0);
    }
}
