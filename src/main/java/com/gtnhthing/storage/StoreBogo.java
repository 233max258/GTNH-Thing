package com.gtnhthing.storage;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.client.event.GuiScreenEvent;
import net.minecraftforge.common.MinecraftForge;

import com.cleanroommc.bogosorter.ClientEventHandler;
import com.cleanroommc.bogosorter.api.BeforeSortEvent;
import com.cleanroommc.bogosorter.api.IBogoSortAPI;
import com.cleanroommc.bogosorter.common.sort.ButtonHandler;
import com.cleanroommc.bogosorter.common.sort.GuiSortingContext;
import com.cleanroommc.bogosorter.common.sort.SortHandler;
import com.gtnhthing.integration.NeiText;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;

public final class StoreBogo {

    private static boolean ready;

    public static void register() {
        try {
            IBogoSortAPI api = IBogoSortAPI.getInstance();
            api.addPlayerSortButtonPosition(StoreMenu.class, null);
            MinecraftForge.EVENT_BUS.register(new StoreBogo());
            api.addCompat(
                StoreMenu.class,
                (menu, builder) -> builder.addSlotGroup(0, menu.cells, menu.columns)
                    .buttonPosSetter((group, pos) -> {
                        int edge = Minecraft.getMinecraft().currentScreen instanceof StoreScreen screen
                            ? screen.sorterEdge()
                            : -1;
                        pos.setEnabled(edge > 0);
                        pos.setTopRight();
                        pos.setHorizontal();
                        pos.setPos(edge, 5);
                    }));
            ready = true;
        } catch (LinkageError | RuntimeException e) {
            org.apache.logging.log4j.LogManager.getLogger("GTNHThing/Storage")
                .warn("BogoSorter integration unavailable", e);
            return;
        }
        if (Boolean.getBoolean("gtnhthing.checkSorter")) verify();
    }

    static int sortKey() {
        return com.cleanroommc.bogosorter.client.keybinds.control.BSKeybinds.sortKeyInGUI.getKeyCode();
    }

    static Comparator<ItemStack> comparator() {
        return ready ? SortHandler.getClientItemComparator() : null;
    }

    @SubscribeEvent
    public void before(BeforeSortEvent event) {
        if (!(event.getContainer() instanceof StoreMenu menu)
            || !(Minecraft.getMinecraft().currentScreen instanceof StoreScreen screen)
            || screen.inventorySlots != menu) return;
        if (screen.sorterEdge() < 0) {
            event.setCanceled(true);
            return;
        }
        if (event.isFromKeybind()) {
            var slot = ClientEventHandler.getSlot(screen);
            if (slot != null && slot.getInventory() instanceof InventoryPlayer) return;
            if (slot == null || slot.getSlotNumber() >= menu.cells) {
                event.setCanceled(true);
                return;
            }
        }
        event.setCanceled(true);
        screen.sort();
    }

    private static void verifyPacking() {
        var random = new java.util.Random(93);
        ItemStack apple = new ItemStack(net.minecraft.init.Items.apple), tagged = apple.copy();
        tagged.setTagCompound(new NBTTagCompound());
        tagged.getTagCompound()
            .setInteger("Variant", 1);
        StoreTile t = new StoreTile(0, 5);
        StoreMenu m = new StoreMenu(new InventoryPlayer(null), t, new NBTTagCompound());
        t.upgrades[0] = new ItemStack(StoreRegistry.STACK[5]);
        for (int i = 0; i < 32; i++) t.put(i, apple, 64);
        t.memory[45] = apple.copy();
        m.apply(0, 0, StorePacking.order(m, comparator()));
        if (t.count(45) != 2048 || t.count(0) != 0) throw new IllegalStateException("memory 2048");
        t.memory[45] = null;
        t.put(45, null, 0);
        int[] ids = { 0, 1, 2 };
        apple.stackSize = 64;
        if (StorePacking.spread(t, apple, ids, false) != 63 || t.count(2) != 21
            || StorePacking.spread(t, apple, ids, true) != 3
            || t.count(0) != 22) throw new IllegalStateException("drag");
        t.put(0, apple, 2047);
        if (StorePacking.spread(t, apple, ids, false) != 43 || t.count(0) != 2048
            || StorePacking.spread(t, apple, new int[] { 1, 1 }, false) != 0) throw new IllegalStateException("cap");
        t.pinned.set(0);
        m.flags[0] = 1;
        t.upgrades[1] = new ItemStack(StoreRegistry.STACK[5]);
        for (int trial = 0; trial < 100; trial++) {
            int[] sum = new int[2];
            for (int i = 1; i < m.cells; i++) {
                int k = random.nextInt(2), n = random.nextInt(65537);
                sum[k] += n;
                t.put(i, k == 0 ? apple : tagged, n);
                m.amounts[i] = n;
            }
            m.apply(0, 0, StorePacking.order(m, comparator()));
            int partial = 0;
            for (int i = 1; i < m.cells; i++) if (t.stacks[i] != null) {
                sum[t.stacks[i].hasTagCompound() ? 1 : 0] -= t.count(i);
                if (t.count(i) < 65536) partial++;
            }
            if (sum[0] != 0 || sum[1] != 0 || partial > 2 || t.count(0) != 2048)
                throw new IllegalStateException("conservation");
        }
        org.apache.logging.log4j.LogManager.getLogger("GTNHThing/Storage")
            .info("Packing passed: 32x64 -> 2048, drag 63/3/43, pinned, 100 NBT trials at 65536");
    }

    private static void verifyNetwork() {
        StoreUpgradePanel panel = new StoreUpgradePanel();
        ItemStack card = new ItemStack(StoreRegistry.modules[6]);
        if (panel.width(card) != 81 || panel.height(card) != 143
            || panel.button(card, 0, 0, 3, 24) != StoreUpgrades.FIELD_GUI
            || panel.button(card, 0, 0, 21, 24) != StoreUpgrades.FIELD_VOID)
            throw new IllegalStateException("void tab geometry");
        for (int i = 0; i < 4; i++)
            if (panel.button(card, 0, 0, 3 + i * 18, 44) != i) throw new IllegalStateException("filter control");
        for (int i = 0; i < 16; i++) if (panel.slot(card, 0, 0, 3 + i % 4 * 18, 65 + i / 4 * 18) != i)
            throw new IllegalStateException("ghost grid");
        StoreTile t = new StoreTile(1, 5), other = new StoreTile(0, 4);
        ItemStack a = new ItemStack(net.minecraft.init.Items.apple),
            iron = new ItemStack(net.minecraft.init.Items.iron_ingot);
        t.install(new ItemStack(StoreRegistry.STACK[5]));
        t.install(new ItemStack(StoreRegistry.STACK[5]));
        t.memory[40] = a.copy();
        var list = java.util.Arrays.asList(other, t);
        if (StoreBus.transfer(list, a, 65536, true, false, false) != 65536 || t.count(40) != 0)
            throw new IllegalStateException("simulation");
        StoreBus.transfer(list, a, 65536, true, true, false);
        if (t.count(40) != 65536 || other.count(0) != 0) throw new IllegalStateException("priority");
        var view = new StoreBus.View(t);
        var req = appeng.api.AEApi.instance()
            .storage()
            .createItemStack(a)
            .setStackSize(50000);
        var contents = appeng.api.AEApi.instance()
            .storage()
            .createItemList();
        view.getAvailableItems(contents, 1);
        if (contents.getFirstItem()
            .getStackSize() != 65536
            || view.extractItems(req, appeng.api.config.Actionable.SIMULATE, null)
                .getStackSize() != 50000
            || t.count(40) != 65536) throw new IllegalStateException("AE simulation");
        view.extractItems(req, appeng.api.config.Actionable.MODULATE, null);
        if (t.count(40) != 15536 || view.injectItems(req, appeng.api.config.Actionable.MODULATE, null) != null
            || t.count(40) != 65536) throw new IllegalStateException("AE commit");
        t.put(2, iron, 12);
        t.toggleLock();
        if (t.accepts(3, a) || !t.accepts(2, iron)) throw new IllegalStateException("lock");
        t.toggleLock();
        if (t.memory[40] == null || t.memory[2] != null) throw new IllegalStateException("unlock");
        t.install(new ItemStack(StoreRegistry.modules[1]));
        ItemStack filter = null;
        for (ItemStack u : t.upgrades) if (StoreUpgrades.panel(u) == StoreUpgrades.PANEL_FILTER) filter = u;
        ItemStack gold = new ItemStack(net.minecraft.init.Items.gold_ingot);
        if (filter == null || StoreUpgrades.type(filter) != StoreUpgrades.BLOCK
            || !StoreUpgrades.setFilter(filter, 0, iron)) throw new IllegalStateException("filter install");
        if (t.permits(iron, true) || !t.permits(a, true)) throw new IllegalStateException("filter block");
        StoreUpgrades.cycle(filter, StoreUpgrades.FIELD_TYPE);
        if (!t.permits(iron, true) || !t.permits(a, true) || t.permits(gold, true))
            throw new IllegalStateException("filter storage");
        StoreUpgrades.cycle(filter, StoreUpgrades.FIELD_TYPE);
        if (!t.permits(iron, true) || t.permits(a, true)) throw new IllegalStateException("filter allow");
        StoreUpgrades.cycle(filter, StoreUpgrades.FIELD_TYPE);
        if (t.permits(iron, true) || !t.permits(a, true)) throw new IllegalStateException("filter block restore");
        NBTTagCompound n = new NBTTagCompound();
        t.writeToNBT(n);
        StoreTile copy = new StoreTile();
        copy.readFromNBT(n);
        if (copy.count(40) != 65536 || copy.count(2) != 12 || copy.permits(iron, true) || copy.canSwap(40, iron))
            throw new IllegalStateException("restore");
        org.apache.logging.log4j.LogManager.getLogger("GTNHThing/Storage")
            .info("Storage pass: AE2 simulation/commit 65536, priority, lock, filter, NBT restore");
    }

    private static void verify() {
        var log = org.apache.logging.log4j.LogManager.getLogger("GTNHThing/Storage");
        try {
            int ok = 0;
            for (int kind = 0; kind < 2; kind++) for (int tier = 0; tier < 6; tier++) {
                StoreMenu menu = new StoreMenu(
                    new InventoryPlayer(null),
                    new StoreTile(kind, tier),
                    new NBTTagCompound());
                StoreScreen screen = new StoreScreen(menu);
                List<GuiButton> buttons = new ArrayList<>();
                new ButtonHandler().onInitGui(new GuiScreenEvent.InitGuiEvent.Post(screen, buttons));
                var ctx = GuiSortingContext.getOrCreate(menu);
                var group = ctx.getNonPlayerSlotGroup();
                if (group != null && group.getSlots()
                    .size() == menu.cells
                    && group.getRowSize() == menu.columns
                    && ctx.getSlotGroup(menu.cells + 36) == null
                    && ctx.getPlayerSlotGroup() != null
                    && buttons.size() == 2) ok++;
            }
            verifyPacking();
            verifyNetwork();
            log.info(
                "BogoSorter native two-button layouts {}/12; NECh full={}, initials={}",
                ok,
                NeiText.matches("钻石箱子", "zuanshixiangzi"),
                NeiText.matches("钻石箱子", "zsxz"));
        } catch (RuntimeException | LinkageError e) {
            log.error("Storage integration test failed", e);
        } finally {
            GuiSortingContext.cleanup();
        }
    }
}
