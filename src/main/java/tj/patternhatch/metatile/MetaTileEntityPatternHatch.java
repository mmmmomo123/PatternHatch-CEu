package tj.patternhatch.metatile;

import appeng.api.config.Actionable;
import appeng.api.config.Settings;
import appeng.api.config.Upgrades;
import appeng.api.networking.GridFlags;
import appeng.api.networking.IGridNode;
import appeng.api.networking.IGrid;
import appeng.api.networking.crafting.ICraftingLink;
import appeng.api.networking.crafting.ICraftingPatternDetails;
import appeng.api.networking.crafting.ICraftingProviderHelper;
import appeng.api.networking.events.MENetworkCraftingPatternChange;
import appeng.api.networking.security.IActionHost;
import appeng.api.networking.storage.IStorageGrid;
import appeng.api.storage.channels.IFluidStorageChannel;
import appeng.api.storage.channels.IItemStorageChannel;
import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.data.IAEFluidStack;
import appeng.api.util.AECableType;
import appeng.api.util.AEPartLocation;
import appeng.api.util.IConfigManager;
import appeng.fluids.util.AEFluidStack;
import appeng.helpers.DualityInterface;
import appeng.helpers.IInterfaceHost;
import appeng.helpers.PatternHelper;
import appeng.me.helpers.MachineSource;
import appeng.me.helpers.AENetworkProxy;
import appeng.me.helpers.IGridProxyable;
import appeng.util.item.AEItemStack;
import appeng.parts.automation.UpgradeInventory;
import appeng.tile.inventory.AppEngInternalInventory;
import appeng.util.inv.IAEAppEngInventory;
import appeng.util.inv.InvOperation;
import com.glodblock.github.common.item.ItemFluidCraftEncodedPattern;
import com.glodblock.github.common.item.ItemFluidEncodedPattern;
import com.glodblock.github.common.item.ItemFluidPacket;
import com.glodblock.github.common.item.fake.FakeItemRegister;
import com.glodblock.github.util.FluidCraftingPatternDetails;
import com.glodblock.github.util.FluidPatternDetails;
import com.google.common.collect.ImmutableSet;
import gregtech.api.capability.IMultipleTankHandler;
import gregtech.api.capability.impl.FluidTankList;
import gregtech.api.capability.impl.GhostCircuitItemStackHandler;
import gregtech.api.gui.GuiTextures;
import gregtech.api.gui.ModularUI;
import gregtech.api.gui.widgets.ClickButtonWidget;
import gregtech.api.gui.widgets.TankWidget;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.metatileentity.MetaTileEntityHolder;
import gregtech.api.metatileentity.interfaces.IGregTechTileEntity;
import gregtech.api.metatileentity.multiblock.IMultiblockAbilityPart;
import gregtech.api.metatileentity.multiblock.MultiblockAbility;
import gregtech.client.renderer.ICubeRenderer;
import gregtech.client.renderer.texture.cube.OrientedOverlayRenderer;
import gregtech.client.renderer.texture.cube.SimpleCubeRenderer;
import gregtech.client.renderer.texture.cube.SimpleSidedCubeRenderer;
import gregtech.common.metatileentities.multi.multiblockpart.MetaTileEntityMultiblockPart;
import net.minecraft.client.resources.I18n;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.InventoryCrafting;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.NonNullList;
import net.minecraft.util.ResourceLocation;
import net.minecraft.world.World;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.IFluidTank;
import net.minecraftforge.fluids.FluidTank;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.IItemHandlerModifiable;
import net.minecraftforge.items.ItemStackHandler;
import tj.patternhatch.api.IPatternHatch;
import tj.patternhatch.api.PatternHatchAbilities;
import tj.patternhatch.gui.PatternSlotWidget;
import tj.patternhatch.machine.PatternMachineLogic;
import tj.patternhatch.gui.SyncedTextWidget;
import tj.patternhatch.pattern.PatternCacheInventory;
import tj.patternhatch.pattern.PatternSlotEntry;

import codechicken.lib.render.CCRenderState;
import codechicken.lib.render.pipeline.IVertexOperation;
import codechicken.lib.vec.Matrix4;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import tj.patternhatch.util.PatternHatchDebug;

/**
 * Pattern Hatch: a multiblock input part with 36 pattern slots, per-slot isolated
 * item/fluid caches, 4 catalyst slots and 1 circuit slot. Directly integrates with
 * AE2 (item + ae2fc fluid patterns) and feeds the host machine via abilities.
 */
public class MetaTileEntityPatternHatch extends MetaTileEntityMultiblockPart
        implements IPatternHatch, IMultiblockAbilityPart<IItemHandlerModifiable>,
        IInterfaceHost {

    public static final int PATTERN_SLOTS = 36;
    public static final int CATALYST_SLOTS = 9;
    public static final int CIRCUIT_SLOTS = 2;
    public static final int FLUID_CATALYST_TANKS = 3;
    public static final int FLUID_CATALYST_CAPACITY = 256000;
    /** 单槽缓存达到该数量时 isBusy 返回 true，让 AE 合成 CPU 暂停推料（默认最大=不门控）。 */
    public static int BUSY_THRESHOLD = Integer.MAX_VALUE;

    private static final ICubeRenderer PATTERN_HATCH_CASING = new SimpleCubeRenderer("machines/pattern_hatch");
    private static final ICubeRenderer PATTERN_HATCH_GTNH_CASING =
            new SimpleSidedCubeRenderer("machines/pattern_hatch_casing");
    private static final OrientedOverlayRenderer PATTERN_HATCH_OVERLAY =
            new OrientedOverlayRenderer("machines/pattern_hatch_overlay");

    /**
     * 样板库存使用 AE2 的 AppEngInternalInventory（36 槽、每槽 1 个）：
     * NAE2 多功能样板工具的按钮处理会把样板库存强转成该类型（否则服务端崩溃），
     * 同时这也与 AE 接口的样板槽语义一致。
     */
    private final AppEngInternalInventory patternInventory = new AppEngInternalInventory(new IAEAppEngInventory() {
        @Override
        public void saveChanges() {
        }

        @Override
        public void onChangeInventory(IItemHandler inv, int slot, InvOperation mc,
                                      ItemStack removedStack, ItemStack newStack) {
        }
    }, PATTERN_SLOTS, 1) {
        @Override
        protected void onContentsChanged(int slot) {
            super.onContentsChanged(slot);
            markDirty();
            notifyCraftingGrid();
        }
    };
    private final PatternSlotEntry[] patternSlots = new PatternSlotEntry[PATTERN_SLOTS];
    private final ItemStackHandler catalystInventory = new ItemStackHandler(CATALYST_SLOTS);
    /** 缓存摘要节流：避免每 tick 都扫描 36 槽 x 9 格并拼接字符串。 */
    private int cacheSummaryCooldown = 0;
    private int statusCooldown = 0;
    private String cachedStatus = "";
    private String cachedCacheSummary = "";
    /** 电路槽 0：虚拟电路（官方幽灵电路处理器，1 槽，不需要放实体物品）。 */
    private final GhostCircuitItemStackHandler ghostCircuit = new GhostCircuitItemStackHandler(this);
    /** 电路槽 1：实体电路（可选，手动放置）。 */
    private final ItemStackHandler circuitInventory = new ItemStackHandler(CIRCUIT_SLOTS);
    /** 对外暴露的电路视图：0 号槽映射虚拟电路，1 号槽映射实体电路。 */
    private final IItemHandler circuitView = new IItemHandler() {
        @Override
        public int getSlots() {
            return CIRCUIT_SLOTS;
        }

        @Override
        public ItemStack getStackInSlot(int slot) {
            return slot == 0 ? ghostCircuit.getStackInSlot(0) : circuitInventory.getStackInSlot(slot);
        }

        @Override
        public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
            return slot == 0 ? stack : circuitInventory.insertItem(slot, stack, simulate);
        }

        @Override
        public ItemStack extractItem(int slot, int amount, boolean simulate) {
            return slot == 0 ? ItemStack.EMPTY : circuitInventory.extractItem(slot, amount, simulate);
        }

        @Override
        public int getSlotLimit(int slot) {
            return circuitInventory.getSlotLimit(slot);
        }
    };
    /** 共享流体催化剂罐：配方中"不消耗"的流体催化剂（如模具液、催化剂液），灌一次永久生效。 */
    private final FluidTank[] fluidCatalystTanks = new FluidTank[FLUID_CATALYST_TANKS];
    /**
     * 供 NAE2 多功能样板工具展示用的“升级仓”：固定报告 3 个样板扩展，
     * 让工具的接口视图解锁全部 4 行（36 槽），且不显示可编辑的升级槽。
     */
    private final UpgradeInventory naeUpgradeInventory = new PatternHatchUpgradeInventory();

    private DualityInterface dualityInterface;
    private AENetworkProxy aeProxy;

    private final IConfigManager configManager = new IConfigManager() {
        private final EnumMap<Settings, Enum<?>> values = new EnumMap<>(Settings.class);

        @Override
        public java.util.Set<Settings> getSettings() {
            return values.keySet();
        }

        @Override
        public void registerSetting(Settings setting, Enum<?> defaultValue) {
            values.put(setting, defaultValue);
        }

        @Override
        public Enum<?> getSetting(Settings setting) {
            return values.get(setting);
        }

        @Override
        public Enum<?> putSetting(Settings setting, Enum<?> value) {
            return values.put(setting, value);
        }

        @Override
        public void writeToNBT(NBTTagCompound tag) {
        }

        @Override
        public void readFromNBT(NBTTagCompound tag) {
        }
    };

    public MetaTileEntityPatternHatch(ResourceLocation metaTileEntityId, int tier) {
        super(metaTileEntityId, tier);
        for (int i = 0; i < patternSlots.length; i++) {
            patternSlots[i] = new PatternSlotEntry(i);
        }
        for (int i = 0; i < FLUID_CATALYST_TANKS; i++) {
            fluidCatalystTanks[i] = new FluidTank(FLUID_CATALYST_CAPACITY);
        }
    }

    @Override
    public MetaTileEntity createMetaTileEntity(IGregTechTileEntity holder) {
        return new MetaTileEntityPatternHatch(metaTileEntityId, getTier());
    }

    @Override
    public void addInformation(ItemStack stack, World world, List<String> tooltip, boolean advanced) {
        super.addInformation(stack, world, tooltip, advanced);
        for (int i = 1; i <= 13; i++) {
            String key = "metaitem.patternhatch.pattern_hatch.tooltip." + i;
            String text = I18n.format(key);
            if (!text.equals(key)) {
                tooltip.add(text);
            }
        }
    }

    // ---------- IPatternHatch ----------

    @Override
    public List<PatternSlotEntry> getPatternSlots() {
        List<PatternSlotEntry> list = new ArrayList<>(patternSlots.length);
        for (PatternSlotEntry entry : patternSlots) {
            list.add(entry);
        }
        return list;
    }

    public IItemHandlerModifiable getPatternInventory() {
        return patternInventory;
    }

    @Override
    public IFluidTank[] getFluidCatalystTanks() {
        return fluidCatalystTanks.clone();
    }

    /** 暴露流体能力：流体管道/泵可直接向催化剂罐灌入或抽出。 */
    @Override
    public IFluidHandler getFluidInventory() {
        return new gregtech.api.capability.impl.FluidTankList(false, (IFluidTank[]) fluidCatalystTanks);
    }

    @Override
    public boolean hasPatterns() {
        for (int i = 0; i < patternInventory.getSlots(); i++) {
            if (!patternInventory.getStackInSlot(i).isEmpty()) {
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean hasCachedItems() {
        for (PatternSlotEntry entry : patternSlots) {
            for (int i = 0; i < entry.getItemCache().getSlots(); i++) {
                if (!entry.getItemCache().getStackInSlot(i).isEmpty()) {
                    return true;
                }
            }
            for (IFluidTank tank : entry.getFluidCache().getTanks()) {
                if (tank.getFluid() != null && tank.getFluidAmount() > 0) {
                    return true;
                }
            }
        }
        return false;
    }

    @Override
    public IItemHandler getCatalystInventory() {
        return catalystInventory;
    }

    @Override
    public IItemHandler getCircuitInventory() {
        return circuitView;
    }

    // ---------- Multiblock abilities ----------

    @Override
    public MultiblockAbility<IItemHandlerModifiable> getAbility() {
        return MultiblockAbility.IMPORT_ITEMS;
    }

    @Override
    public void registerAbilities(List<IItemHandlerModifiable> abilityList) {
        // 官方 GTCEu 的一个部件只能声明一种能力（getAbility() = IMPORT_ITEMS），
        // 这里注册一个 0 槽惰性处理器，仅用于满足多方块结构的「输入总线」计数。
        // 真正的喂料走 PatternMachineLogic 的活动槽视图，不会吞掉样板材料。
        // 注意：必须每次 new 独立实例，ItemHandlerList 不允许同一实例重复出现
        // （多个样板仓同机时会抛 "Attempted to add item handler ... twice"）。
        abilityList.add(new ItemStackHandler(0));
    }
    public EnumSet<EnumFacing> getConnectableSides() {
        return EnumSet.allOf(EnumFacing.class);
    }

    // ---------- AE2 grid access (mirrors MetaTileEntityAEHostablePart) ----------

    @Override
    public AENetworkProxy getProxy() {
        if (aeProxy == null) {
            aeProxy = new AENetworkProxy((IGridProxyable) getHolder(), "mte_proxy", getStackForm(), true);
            aeProxy.setFlags(GridFlags.REQUIRE_CHANNEL);
            aeProxy.setValidSides(getConnectableSides());
            aeProxy.setIdlePowerUsage(1.0);
        }
        if (!aeProxy.isReady() && getWorld() != null) {
            aeProxy.onReady();
        }
        return aeProxy;
    }

    @Override
    public AECableType getCableConnectionType(AEPartLocation dir) {
        return AECableType.SMART;
    }

    @Override
    public void update() {
        super.update();
        if (getWorld() != null && !getWorld().isRemote) {
            getProxy();
        }
    }

    @Override
    public void onLoad() {
        super.onLoad();
        updateConnectableSides();
    }

    private void updateConnectableSides() {
        getProxy().setValidSides(getConnectableSides());
    }

    // ---------- AE2 IInterfaceHost ----------

    @Override
    public void provideCrafting(ICraftingProviderHelper craftingTracker) {
        World world = getWorld();
        if (world == null) {
            return;
        }
        syncPatternsToDuality();
        int registered = 0;
        for (int i = 0; i < patternInventory.getSlots(); i++) {
            ItemStack patternStack = patternInventory.getStackInSlot(i);
            if (patternStack.isEmpty()) {
                continue;
            }
            ICraftingPatternDetails details = null;
            // 1) ae2fc extended processing patterns (Cnt long counts)
            try {
                FluidPatternDetails fluidDetails = new FluidPatternDetails(patternStack);
                if (fluidDetails.readFromStack()) {
                    details = fluidDetails;
                }
            } catch (Exception ignored) {
            }
            // 2) ae2fc crafting-type fluid patterns
            if (details == null) {
                try {
                    details = FluidCraftingPatternDetails.GetFluidPattern(patternStack, world);
                } catch (Exception ignored) {
                }
            }
            // 3) vanilla item patterns
            if (details == null) {
                PatternHelper helper = new PatternHelper(patternStack, world);
                if (helper != null) {
                    details = helper;
                }
            }
            if (details != null) {
                logPatternDetails(details, "register");
                craftingTracker.addCraftingOption(this, details);
                registered++;
            }
        }
        PatternHatchDebug.log("[PatternHatch] provideCrafting called, patterns registered=" + registered);
    }

    @Override
    public boolean pushPattern(ICraftingPatternDetails patternDetails, InventoryCrafting craftingInv) {
        logPatternDetails(patternDetails, "push");
        ItemStack patternStack = patternDetails.getPattern();
        int slotIndex = -1;
        for (int i = 0; i < patternInventory.getSlots(); i++) {
            if (ItemStack.areItemStacksEqual(patternInventory.getStackInSlot(i), patternStack)) {
                slotIndex = i;
                break;
            }
        }
        if (slotIndex < 0) {
            return false;
        }
        PatternHatchDebug.log("[PatternHatch] pushPattern slot=" + slotIndex);
        PatternSlotEntry entry = patternSlots[slotIndex];
        boolean fluidFilledFromInv = false;
        for (int i = 0; i < craftingInv.getSizeInventory(); i++) {
            ItemStack input = craftingInv.getStackInSlot(i);
            if (input.isEmpty()) {
                continue;
            }
            if (input.getItem() instanceof ItemFluidPacket) {
                Object unpacked = FakeItemRegister.getStack(input);
                if (unpacked instanceof FluidStack) {
                    FluidStack toFill = (FluidStack) unpacked;
                    int filled = entry.getFluidCache().fill(toFill, true);
                    if (filled < toFill.amount) {
                        // 9 个缓存罐都被其它流体占满了：拒绝本次投递，让 AE 稍后重试。
                        // 绝不能静默丢料 —— 静默丢料会让合成 CPU 永远停在「合成中」
                        // （它以为输入已交付，却永远等不到产物回流）。
                        PatternHatchDebug.log("[PatternHatch] pushPattern fluid cache full, rejected slot=" + slotIndex
                                + " fluid=" + toFill.getFluid().getName() + " want=" + toFill.amount + " got=" + filled);
                        return false;
                    }
                    fluidFilledFromInv = true;
                    PatternHatchDebug.log("[PatternHatch] pushPattern fluid=" + toFill.getFluid().getName()
                            + " x" + toFill.amount);
                }
            } else {
                PatternHatchDebug.log("[PatternHatch] pushPattern item=" + input.getItem().getRegistryName() + " x" + input.getCount());
                if (entry.getItemCache().getTotalCount() + input.getCount() > PatternCacheInventory.CACHE_ITEM_CAP) {
                    // 缓存已达上限：拒绝本次投递，AE 会稍后重试，避免缓存无限堆积导致超产
                    PatternHatchDebug.log("[PatternHatch] pushPattern cache cap reached, rejected slot=" + slotIndex);
                    return false;
                }
                entry.getItemCache().forceInsert(input);
            }
        }
        // Fallback: unpack fluid packets directly from the pattern details.
        boolean fluidRejected = false;
        try {
            // 从 crafting 库存已经解包过流体时，不再从 pattern 详情重复填充，
            // 否则每次 push 流体都会双份入缓存（10 批推 2880mB 而非 1440mB）。
            if (!fluidFilledFromInv) {
                for (IAEItemStack fluidInput : patternDetails.getCondensedInputs()) {
                    if (fluidInput == null) {
                        continue;
                    }
                    Object unpacked = FakeItemRegister.getStack(fluidInput);
                    FluidStack fs = null;
                    if (unpacked instanceof FluidStack) {
                        fs = (FluidStack) unpacked;
                    } else if (unpacked instanceof appeng.api.storage.data.IAEFluidStack) {
                        fs = ((appeng.api.storage.data.IAEFluidStack) unpacked).getFluidStack();
                    }
                    if (fs != null && entry.getFluidCache().fill(fs, true) < fs.amount) {
                        fluidRejected = true;
                    }
                }
            }
        } catch (Exception ignored) {
        }
        if (fluidRejected) {
            PatternHatchDebug.log("[PatternHatch] pushPattern fluid cache full (fallback), rejected slot=" + slotIndex);
            return false;
        }
        markDirty();
        int total = 0;
        for (int i = 0; i < entry.getItemCache().getSlots(); i++) {
            ItemStack s = entry.getItemCache().getStackInSlot(i);
            if (!s.isEmpty()) {
                total += s.getCount();
            }
        }
        PatternHatchDebug.log("[PatternHatch] pushPattern done slot=" + slotIndex + " cacheTotal=" + total);
        return true;
    }

    @Override
    public boolean isBusy() {
        // 缓存达到一批量时报告忙：AE 合成 CPU 会暂停推料，等机器吃完一批、
        // 产物回流后再推，防止 CPU 在回流延迟窗口内超前推料导致超产（无中生有）
        for (PatternSlotEntry entry : patternSlots) {
            if (entry.getItemCache().getTotalCount() >= BUSY_THRESHOLD) {
                return true;
            }
        }
        return false;
    }

    @Override
    public ImmutableSet<ICraftingLink> getRequestedJobs() {
        return ImmutableSet.of();
    }

    @Override
    public IAEItemStack injectCraftedItems(ICraftingLink input, IAEItemStack acceptedItems, Actionable mode) {
        return acceptedItems;
    }

    @Override
    public void jobStateChange(ICraftingLink link) {
    }

    @Override
    public IGridNode getActionableNode() {
        return getProxy().getNode();
    }

    @Override
    public DualityInterface getInterfaceDuality() {
        if (dualityInterface == null) {
            dualityInterface = new DualityInterface(getProxy(), this);
        }
        return dualityInterface;
    }

    @Override
    public EnumSet<EnumFacing> getTargets() {
        return getConnectableSides();
    }

    @Override
    public TileEntity getTileEntity() {
        return (TileEntity) getHolder();
    }

    @Override
    public void saveChanges() {
        markDirty();
    }

    @Override
    public int getInstalledUpgrades(Upgrades upgrades) {
        return 0;
    }

    @Override
    public TileEntity getTile() {
        return (TileEntity) getHolder();
    }

    @Override
    public IConfigManager getConfigManager() {
        return configManager;
    }

    @Override
    public IItemHandler getInventoryByName(String name) {
        if ("patterns".equals(name)) {
            return patternInventory;
        }
        if ("upgrades".equals(name)) {
            return naeUpgradeInventory;
        }
        return null;
    }

    /**
     * 给 NAE2 多功能样板工具用的“接口升级仓”：固定视作已安装 3 个样板扩展，
     * 使接口视图的 4 行（36 槽）全部可用；槽位为 0，GUI 不显示可编辑升级槽。
     */
    private static final class PatternHatchUpgradeInventory extends UpgradeInventory {

        PatternHatchUpgradeInventory() {
            super(new IAEAppEngInventory() {
                @Override
                public void saveChanges() {
                }

                @Override
                public void onChangeInventory(IItemHandler inv, int slot, InvOperation mc,
                                              ItemStack removedStack, ItemStack newStack) {
                }
            }, 0);
        }

        @Override
        public int getMaxInstalled(Upgrades upgrades) {
            return 0;
        }

        @Override
        public int getInstalledUpgrades(Upgrades upgrades) {
            return upgrades == Upgrades.PATTERN_EXPANSION ? 3 : 0;
        }
    }

    private void syncPatternsToDuality() {
        DualityInterface duality = getInterfaceDuality();
        if (duality == null) {
            return;
        }
        IItemHandler dualityPatterns = duality.getPatterns();
        if (dualityPatterns instanceof IItemHandlerModifiable) {
            IItemHandlerModifiable modifiable = (IItemHandlerModifiable) dualityPatterns;
            for (int i = 0; i < Math.min(patternInventory.getSlots(), 36); i++) {
                modifiable.setStackInSlot(i, patternInventory.getStackInSlot(i));
            }
        }
    }

    private void notifyCraftingGrid() {
        if (getWorld() == null || getWorld().isRemote) {
            return;
        }
        try {
            getProxy().getGrid().postEvent(new MENetworkCraftingPatternChange(this, getProxy().getNode()));
        } catch (Exception ignored) {
        }
    }

    private void logPatternDetails(ICraftingPatternDetails details, String tag) {
        try {
            if (details != null && details.getPattern() != null && details.getPattern().getTagCompound() != null) {
                PatternHatchDebug.log("[PatternHatch] pattern " + tag + " nbt=" + details.getPattern().getTagCompound());
            }
            StringBuilder sb = new StringBuilder("[PatternHatch] pattern " + tag + " class="
                    + details.getClass().getSimpleName() + " inputs=");
            appendStackSummary(sb, details.getCondensedInputs());
            sb.append(" outputs=");
            appendStackSummary(sb, details.getCondensedOutputs());
            PatternHatchDebug.log(sb.toString());
        } catch (Exception ignored) {
        }
    }

    private void appendStackSummary(StringBuilder sb, IAEItemStack[] stacks) {
        if (stacks == null) {
            sb.append("null; ");
            return;
        }
        for (IAEItemStack stack : stacks) {
            if (stack == null) {
                continue;
            }
            try {
                Object unpacked = FakeItemRegister.getStack(stack);
                if (unpacked instanceof FluidStack) {
                    sb.append(((FluidStack) unpacked).getFluid().getName())
                            .append("x").append(((FluidStack) unpacked).amount).append(", ");
                } else {
                    ItemStack item = stack.createItemStack();
                    sb.append(item.getItem().getRegistryName())
                            .append("x").append(stack.getStackSize()).append(", ");
                }
            } catch (Exception e) {
                sb.append("?x").append(stack.getStackSize()).append(", ");
            }
        }
    }

    @Override
    protected boolean openGUIOnRightClick() {
        return true;
    }

    @Override
    public ICubeRenderer getBaseTexture() {
        if (getController() != null) {
            return super.getBaseTexture();
        }
        return PATTERN_HATCH_GTNH_CASING;
    }

    @Override
    public void renderMetaTileEntity(CCRenderState renderState, Matrix4 translation, IVertexOperation[] pipeline) {
        super.renderMetaTileEntity(renderState, translation, pipeline);
        PATTERN_HATCH_OVERLAY.renderOrientedState(renderState, translation, pipeline, getFrontFacing(), false, false);
    }

    @Override
    protected ModularUI createUI(EntityPlayer entityPlayer) {
        ModularUI.Builder builder = ModularUI.builder(
                gregtech.api.gui.resources.TextureArea.fullImage("textures/gui/hatch_bg.png"), 280, 236);
        tj.patternhatch.gui.HatchSlotState slotState = new tj.patternhatch.gui.HatchSlotState();
        builder.widget(new tj.patternhatch.gui.HatchStateWidget(0, 0, slotState,
                () -> PatternMachineLogic.getActiveSlotIndex(this)));
        builder.widget(new tj.patternhatch.gui.ShadowLabelWidget(8, 5, "container.patternhatch.pattern_hatch", -1));
        gregtech.api.gui.resources.TextureArea line =
                gregtech.api.gui.resources.TextureArea.fullImage("textures/gui/line.png");
        builder.widget(new tj.patternhatch.gui.FilledRectWidget(7, 13, 163, 77, 0xFF5C6074));
        builder.widget(new tj.patternhatch.gui.FilledRectWidget(8, 14, 161, 75, 0xFF464A5C));
        builder.widget(new tj.patternhatch.gui.FilledRectWidget(9, 15, 159, 73, 0xFF2C2C38));
        for (int row = 1; row < 4; row++) {
            builder.image(8, 15 + row * 18, 160, 1, line);
        }
        for (int col = 1; col < 9; col++) {
            builder.image(7 + col * 18, 14, 1, 74, line);
        }
        for (int row = 0; row < 4; row++) {
            for (int col = 0; col < 9; col++) {
                builder.widget(new PatternSlotWidget(patternInventory, row * 9 + col, 8 + col * 18, 16 + row * 18, slotState));
            }
        }
        builder.widget(new tj.patternhatch.gui.ShadowLabelWidget(8, 90, "container.patternhatch.catalysts", 0xFFFFFFFF));
        for (int i = 0; i < CATALYST_SLOTS; i++) {
            gregtech.api.gui.widgets.SlotWidget slot = new gregtech.api.gui.widgets.SlotWidget(catalystInventory, i, 8 + i * 18, 100, true, true);
            slot.setBackgroundTexture(GuiTextures.SLOT);
            builder.widget(slot);
        }
        builder.widget(new tj.patternhatch.gui.ShadowLabelWidget(8, 122, "container.patternhatch.circuit", 0xFFFFFFFF));
        // 电路槽 0：编程电路（官方 GTCEu 的 GhostCircuitSlotWidget 需要 GhostCircuitItemStackHandler，
        // 移植版暂时改为实体槽位，手动放入编程电路即可）
        // 注意：GT 的 GhostCircuitSlotWidget.drawInForeground 会在悬停时无条件调用
        // LocalizationUtils.formatLines(tooltipText, ...)，tooltipText 为 null 时
        // String.format(null) 会直接抛 NPE。必须显式设置 tooltipText。
        gregtech.api.gui.widgets.SlotWidget circuitSlot0 =
                new gregtech.api.gui.widgets.GhostCircuitSlotWidget(ghostCircuit, 0, 8, 132)
                        .setTooltipText("patternhatch.gui.circuit.tooltip");
        circuitSlot0.setBackgroundTexture(GuiTextures.SLOT);
        builder.widget(circuitSlot0);        // 电路槽 1：实体电路（可选，放物品时同样参与匹配）
        gregtech.api.gui.widgets.SlotWidget circuitSlot1 =
                new gregtech.api.gui.widgets.SlotWidget(circuitInventory, 1, 26, 132, true, true);
        circuitSlot1.setBackgroundTexture(GuiTextures.SLOT);
        builder.widget(circuitSlot1);

        // Right-hand column showing the full cache summary (items + fluids), synced from the server.
        builder.widget(new SyncedTextWidget(176, 20, 96, 13, this::buildCacheSummaryText));
        builder.widget(new tj.patternhatch.gui.ShadowLabelWidget(176, 160, "patternhatch.gui.status.title", 0xFF9696AC));
        builder.widget(new SyncedTextWidget(176, 172, 96, 6, this::buildStatusText));
        // "弹回AE"按钮：放在两个电路槽右边
        builder.widget(new ClickButtonWidget(46, 132, 68, 14,
                "widget.patternhatch.return_to_ae", data -> returnCacheToAE()));
        // 3 个流体催化剂罐：弹回AE按钮右侧，可用流体容器点击灌入/抽出，也可接流体管道
        for (int i = 0; i < FLUID_CATALYST_TANKS; i++) {
            int tankX = 118 + i * 18;
            // 给流体罐补一圈边框，和左边的槽位/按钮统一风格
            builder.widget(new tj.patternhatch.gui.FilledRectWidget(tankX - 1, 131, 20, 20, 0xFF5C6074));
            builder.widget(new tj.patternhatch.gui.FilledRectWidget(tankX, 132, 18, 18, 0xFF2C2C38));
            TankWidget tankWidget = new TankWidget(fluidCatalystTanks[i], tankX, 132, 18, 18)
                    .setContainerClicking(true, true)
                    .setBackgroundTexture(GuiTextures.FLUID_SLOT);
            builder.widget(tankWidget);
        }

        builder.bindPlayerInventory(entityPlayer.inventory, GuiTextures.SLOT, 8, 156);
        return builder.build(getHolder(), entityPlayer);
    }

    /**
     * 把 NAE2 多功能样板工具（手持或背包内）里存储的样板搬进仓室空槽，
     * 用于快捷把 AE 接口里的样板搬到样板仓：接口 → 工具 → 仓室。
     */
    public void importPatternsFromTool(EntityPlayer player) {
        if (getWorld() == null || getWorld().isRemote || player == null) {
            return;
        }
        ItemStack tool = findPatternMultiTool(player);
        if (tool == null || tool.isEmpty() || !tool.hasTagCompound()) {
            PatternHatchDebug.log("[PatternHatch] import tool: no NAE2 pattern tool found");
            return;
        }
        try {
            NBTTagCompound root = tool.getTagCompound();
            NBTTagCompound invTag = root.getCompoundTag("inv");
            NBTTagList items = invTag.getTagList("Items", 10);
            List<ItemStack> patterns = new ArrayList<>();
            for (int i = 0; i < items.tagCount(); i++) {
                ItemStack s = new ItemStack(items.getCompoundTagAt(i));
                if (!s.isEmpty()) {
                    patterns.add(s);
                }
            }
            if (patterns.isEmpty()) {
                PatternHatchDebug.log("[PatternHatch] import tool: tool has no patterns");
                return;
            }
            int idx = 0;
            int moved = 0;
            for (ItemStack p : patterns) {
                while (idx < patternInventory.getSlots() && !patternInventory.getStackInSlot(idx).isEmpty()) {
                    idx++;
                }
                if (idx >= patternInventory.getSlots()) {
                    break;
                }
                patternInventory.setStackInSlot(idx, p.copy());
                idx++;
                moved++;
            }
            if (moved == 0) {
                PatternHatchDebug.log("[PatternHatch] import tool: hatch is full");
                return;
            }
            // 从工具里移除已搬走的样板（保留放不下的）
            int removed = 0;
            NBTTagList newItems = new NBTTagList();
            for (int i = 0; i < items.tagCount(); i++) {
                if (removed < moved) {
                    removed++;
                    continue;
                }
                newItems.appendTag(items.getCompoundTagAt(i));
            }
            if (newItems.tagCount() == 0) {
                root.removeTag("inv");
            } else {
                invTag.setTag("Items", newItems);
            }
            PatternHatchDebug.log("[PatternHatch] import tool: moved " + moved + " patterns into hatch");
            markDirty();
            notifyCraftingGrid();
        } catch (Exception e) {
            PatternHatchDebug.warn("[PatternHatch] import tool error: " + e);
        }
    }

    private static ItemStack findPatternMultiTool(EntityPlayer player) {
        ItemStack held = player.getHeldItemMainhand();
        if (isPatternMultiTool(held)) {
            return held;
        }
        for (int i = 0; i < player.inventory.getSizeInventory(); i++) {
            ItemStack s = player.inventory.getStackInSlot(i);
            if (isPatternMultiTool(s)) {
                return s;
            }
        }
        return ItemStack.EMPTY;
    }

    private static boolean isPatternMultiTool(ItemStack s) {
        if (s == null || s.isEmpty() || s.getItem() == null) {
            return false;
        }
        return "co.neeve.nae2.common.items.patternmultitool.ToolPatternMultiTool"
                .equals(s.getItem().getClass().getName());
    }

    /**
     * 把 36 个样板槽的缓存物品/流体全部送回 ME 网络（放不下的留在缓存里），
     * 避免拆方块时几万物品掉落。
     */
    @Override
    public void returnCacheToAE() {
        if (getWorld() == null || getWorld().isRemote) {
            return;
        }
        try {
            IGrid grid = getProxy().getGrid();
            if (grid == null) {
                return;
            }
            IStorageGrid storage = grid.getCache(IStorageGrid.class);
            MachineSource source = new MachineSource((IActionHost) getHolder());
            IItemStorageChannel itemChannel =
                    appeng.api.AEApi.instance().storage().getStorageChannel(IItemStorageChannel.class);
            IFluidStorageChannel fluidChannel =
                    appeng.api.AEApi.instance().storage().getStorageChannel(IFluidStorageChannel.class);
            long itemTotal = 0;
            long fluidTotal = 0;
            for (PatternSlotEntry entry : patternSlots) {
                for (int i = 0; i < entry.getItemCache().getSlots(); i++) {
                    ItemStack stack = entry.getItemCache().getStackInSlot(i);
                    if (stack.isEmpty()) {
                        continue;
                    }
                    IAEItemStack left = storage.getInventory(itemChannel)
                            .injectItems(AEItemStack.fromItemStack(stack), Actionable.MODULATE, source);
                    ItemStack remaining = left == null ? ItemStack.EMPTY : left.createItemStack();
                    itemTotal += stack.getCount() - remaining.getCount();
                    entry.getItemCache().setStackInSlot(i, remaining);
                }
                for (IFluidTank tank : entry.getFluidCache().getTanks()) {
                    FluidStack fs = tank.getFluid();
                    if (fs == null || fs.amount <= 0) {
                        continue;
                    }
                    FluidStack before = fs.copy();
                    IAEFluidStack left = storage.getInventory(fluidChannel)
                            .injectItems(AEFluidStack.fromFluidStack(before), Actionable.MODULATE, source);
                    int injected = before.amount - (left == null ? 0 : (int) left.getStackSize());
                    if (injected > 0) {
                        tank.drain(injected, true);
                        fluidTotal += injected;
                    }
                }
            }
            markDirty();
            PatternHatchDebug.log("[PatternHatch] return to AE: items=" + itemTotal + " fluids=" + fluidTotal);
        } catch (Exception e) {
            PatternHatchDebug.log("[PatternHatch] return to AE failed: " + e);
        }
    }

    /** 供右侧状态栏显示的结构化文本（服务端生成，客户端本地化）。 */
    private String buildStatusText() {
        // 节流：状态栏每 tick 都被 SyncedTextWidget 拉取，36 槽全量扫描没必要那么频繁
        if (statusCooldown > 0) {
            statusCooldown--;
            return cachedStatus;
        }
        statusCooldown = 5;
        cachedStatus = buildStatusTextNow();
        return cachedStatus;
    }

    private String buildStatusTextNow() {
        int cached = PatternMachineLogic.countCachedSlots(this);
        if (cached == 0) {
            return "S|EMPTY";
        }
        int active = PatternMachineLogic.getActiveSlotIndex(this);
        StringBuilder sb = new StringBuilder();
        if (active >= 0) {
            sb.append("S|RUN|").append(active + 1);
        } else {
            // 待机：可能是等 AE 推料、输出仓满、缺电或红石停用，不武断判定成缺料
            sb.append("S|IDLE_HAS|").append(cached);
        }
        sb.append("`n").append("S|CACHED|").append(cached);
        return sb.toString();
    }

    private String buildCacheSummaryText() {
        if (cacheSummaryCooldown > 0) {
            cacheSummaryCooldown--;
            return cachedCacheSummary;
        }
        cacheSummaryCooldown = 10;
        cachedCacheSummary = buildCacheSummaryNow();
        return cachedCacheSummary;
    }

    /** 真正扫描缓存并生成结构化条目（仅供 buildCacheSummaryText 节流调用）。 */
    private String buildCacheSummaryNow() {
        StringBuilder sb = new StringBuilder();
        for (PatternSlotEntry entry : patternSlots) {
            for (int s = 0; s < entry.getItemCache().getSlots(); s++) {
                ItemStack stack = entry.getItemCache().getStackInSlot(s);
                if (!stack.isEmpty()) {
                    if (sb.length() > 0) {
                        sb.append("\n");
                    }
                    // 结构化数据：客户端负责本地化显示名
                    sb.append("I|").append(entry.getSlotIndex() + 1).append("|")
                            .append(stack.getItem().getRegistryName()).append("|")
                            .append(stack.getItemDamage()).append("|").append(stack.getCount());
                }
            }
            for (IFluidTank tank : entry.getFluidCache().getTanks()) {
                if (tank.getFluid() != null && tank.getFluidAmount() > 0) {
                    if (sb.length() > 0) {
                        sb.append("\n");
                    }
                    sb.append("F|").append(entry.getSlotIndex() + 1).append("|")
                            .append(tank.getFluid().getFluid().getName()).append("|")
                            .append(tank.getFluidAmount());
                }
            }
        }
        return sb.toString();
    }

    // ---------- NBT ----------

    @Override
    public NBTTagCompound writeToNBT(NBTTagCompound data) {
        super.writeToNBT(data);
        data.setTag("PatternInventory", patternInventory.serializeNBT());
        data.setTag("CatalystInventory", catalystInventory.serializeNBT());
        data.setTag("CircuitInventory", circuitInventory.serializeNBT());
        NBTTagCompound ghostCircuitTag = new NBTTagCompound();
        ghostCircuit.write(ghostCircuitTag);
        data.setTag("GhostCircuit", ghostCircuitTag);
        NBTTagCompound slotsTag = new NBTTagCompound();
        for (PatternSlotEntry entry : patternSlots) {
            slotsTag.setTag("Slot_" + entry.getSlotIndex(), entry.writeToNBT(new NBTTagCompound()));
        }
        data.setTag("PatternSlots", slotsTag);
        NBTTagCompound catalystFluidsTag = new NBTTagCompound();
        for (int i = 0; i < FLUID_CATALYST_TANKS; i++) {
            catalystFluidsTag.setTag("Tank_" + i, fluidCatalystTanks[i].writeToNBT(new NBTTagCompound()));
        }
        data.setTag("FluidCatalystTanks", catalystFluidsTag);
        return data;
    }

    @Override
    public void readFromNBT(NBTTagCompound data) {
        super.readFromNBT(data);
        if (data.hasKey("PatternInventory")) {
            patternInventory.deserializeNBT(data.getCompoundTag("PatternInventory"));
        }
        if (data.hasKey("CatalystInventory")) {
            catalystInventory.deserializeNBT(data.getCompoundTag("CatalystInventory"));
        }
        if (data.hasKey("CircuitInventory")) {
            circuitInventory.deserializeNBT(data.getCompoundTag("CircuitInventory"));
        }
        // 0.1.49 起电路槽 0 改成虚拟电路，底层槽 0 不再显示。
        // 旧存档若在槽 0 放过实体电路，这里迁移到槽 1，避免物品变成"隐形物品"。
        net.minecraft.item.ItemStack legacyCircuit = circuitInventory.getStackInSlot(0);
        if (!legacyCircuit.isEmpty() && circuitInventory.getStackInSlot(1).isEmpty()) {
            circuitInventory.setStackInSlot(1, legacyCircuit);
            circuitInventory.setStackInSlot(0, net.minecraft.item.ItemStack.EMPTY);
        }
        if (data.hasKey("GhostCircuit")) {
            ghostCircuit.read(data.getCompoundTag("GhostCircuit"));
        }
        if (data.hasKey("PatternSlots")) {
            NBTTagCompound slotsTag = data.getCompoundTag("PatternSlots");
            for (PatternSlotEntry entry : patternSlots) {
                String key = "Slot_" + entry.getSlotIndex();
                if (slotsTag.hasKey(key)) {
                    entry.readFromNBT(slotsTag.getCompoundTag(key));
                }
            }
        }
        if (data.hasKey("FluidCatalystTanks")) {
            NBTTagCompound catalystFluidsTag = data.getCompoundTag("FluidCatalystTanks");
            for (int i = 0; i < FLUID_CATALYST_TANKS && catalystFluidsTag.hasKey("Tank_" + i); i++) {
                fluidCatalystTanks[i].readFromNBT(catalystFluidsTag.getCompoundTag("Tank_" + i));
            }
        }
    }

    @Override
    public void clearMachineInventory(NonNullList<ItemStack> drops) {
        super.clearMachineInventory(drops);
        for (int i = 0; i < patternInventory.getSlots(); i++) {
            addDrops(drops, patternInventory.getStackInSlot(i));
        }
        for (int i = 0; i < catalystInventory.getSlots(); i++) {
            addDrops(drops, catalystInventory.getStackInSlot(i));
        }
        for (int i = 0; i < circuitInventory.getSlots(); i++) {
            addDrops(drops, circuitInventory.getStackInSlot(i));
        }
        for (PatternSlotEntry entry : patternSlots) {
            for (int i = 0; i < entry.getItemCache().getSlots(); i++) {
                addDrops(drops, entry.getItemCache().getStackInSlot(i));
            }
        }
    }

    private void addDrops(NonNullList<ItemStack> drops, ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return;
        }
        int max = stack.getMaxStackSize();
        int remaining = stack.getCount();
        while (remaining > 0) {
            ItemStack part = stack.copy();
            int take = Math.min(remaining, max);
            part.setCount(take);
            drops.add(part);
            remaining -= take;
        }
    }
}
