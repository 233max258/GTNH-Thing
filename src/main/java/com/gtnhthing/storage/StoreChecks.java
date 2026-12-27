package com.gtnhthing.storage;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.init.Items;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.InventoryCrafting;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.crafting.CraftingManager;
import net.minecraft.item.crafting.IRecipe;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.oredict.OreDictionary;
import net.minecraftforge.oredict.ShapedOreRecipe;
import net.minecraftforge.oredict.ShapelessOreRecipe;

public final class StoreChecks {

    private StoreChecks() {}

    public static void run() {
        var log = org.apache.logging.log4j.LogManager.getLogger("GTNHThing/Storage");
        int tested = 0;
        for (int capacity : new int[] { 0, 1, 2 })
            for (int initial : new int[] { 0, 1, 32, 63, 64, 65, 2047, 2048, 65535, 65536 })
                for (int cursor : new int[] { 0, 1, 32, 64 }) for (int button = 0; button < 2; button++) {
                    StoreMenu local = menu(capacity), server = menu(capacity);
                    ItemStack apple = new ItemStack(Items.apple);
                    if (initial > server.tile.limit(apple)) continue;
                    server.tile.put(0, apple, initial);
                    local.amounts[0] = initial;
                    local.tile.stacks[0] = StoreTile.copy(apple, Math.min(64, initial));
                    ItemStack a = StoreClick.apply(local, 0, StoreTile.copy(apple, cursor), button == 1, true);
                    ItemStack b = StoreClick.apply(server, 0, StoreTile.copy(apple, cursor), button == 1, false);
                    if (!ItemStack.areItemStacksEqual(a, b)
                        || !ItemStack.areItemStacksEqual(local.tile.stacks[0], server.tile.stacks[0])
                        || local.amounts[0] != server.tile.count(0)
                        || initial + cursor != local.amounts[0] + (a == null ? 0 : a.stackSize))
                        throw new IllegalStateException("Click mismatch");
                    tested++;
                }
        log.info("Storage click parity and conservation: {} cases", tested);
        checkTransfers();
        checkAutomation();
        checkPackedStorage();
        checkQuickCraft();
        checkDoubleProtocol();
        checkPairs();
        checkUpgradePanels();
        checkVoid();
        checkCompletion();
        Set<Item> outputs = new HashSet<>(), matched = new HashSet<>();
        int recipes = 0, valid = 0;
        for (IRecipe recipe : CraftingManager.getInstance()
            .getRecipeList()) {
            if (recipe == null || recipe.getClass()
                .getEnclosingClass() != StoreRecipes.class) continue;
            recipes++;
            Item item = recipe.getRecipeOutput()
                .getItem();
            outputs.add(item);
            Object[] ingredients = recipe instanceof ShapedOreRecipe shaped ? shaped.getInput()
                : ((ShapelessOreRecipe) recipe).getInput()
                    .toArray();
            if (testRecipe(recipe, ingredients)) {
                valid++;
                matched.add(item);
            } else log.warn("Unresolved recipe: {}", item.getUnlocalizedName());
        }
        log.info(
            "Storage recipes: registered={}, matched={}, outputs={}, craftable={}",
            recipes,
            valid,
            outputs.size(),
            matched.size());
        for (String key : Arrays.asList(
            "ingotCopper",
            "blockCopper",
            "ingotDarkSteel",
            "blockDarkSteel",
            "gemDiamond",
            "slabWood",
            "stickWood",
            "dustRedstone"))
            if (OreDictionary.getOres(key)
                .isEmpty()) log.warn("Missing ore: {}", key);
    }

    private static void checkTransfers() {
        Item bucket = Items.water_bucket;
        for (Object value : Item.itemRegistry) {
            Item item = (Item) value;
            String name = Item.itemRegistry.getNameForObject(item)
                .toLowerCase(java.util.Locale.ROOT);
            if (name.startsWith("enderio:bucket") && name.replace("_", "")
                .contains("cloudseed") && !name.contains("concentrated")) {
                bucket = item;
                break;
            }
        }
        ItemStack unit = new ItemStack(bucket);
        StoreTile t = new StoreTile(0, 3);
        if (t.limit(unit) != 1) throw new IllegalStateException("base bucket limit");
        for (int i = 0; i < 2; i++) t.upgrades[i] = new ItemStack(StoreRegistry.STACK[4]);
        if (t.limit(unit) != 256) throw new IllegalStateException("bucket multiplier");
        int[] order = new int[t.size()];
        for (int i = 0; i < t.size(); i++) {
            order[i] = i;
            t.put(i, unit, 1);
        }
        if (!StorePacking.compact(t, order) || t.count(0) != 81 || t.count(1) != 0)
            throw new IllegalStateException("compact buckets");
        InventoryPlayer p = new InventoryPlayer(null);
        if (StoreTransfer.execute(t, p, false, true) != 0 || StoreTransfer.execute(t, p, false, false) != 27
            || t.count(0) != 54
            || p.mainInventory[0] != null) throw new IllegalStateException("withdraw limit");
        for (int i = 9; i < 36; i++)
            if (p.mainInventory[i].stackSize != 1) throw new IllegalStateException("invalid player stack");
        if (StoreTransfer.execute(t, p, true, true) != 27 || t.count(0) != 81)
            throw new IllegalStateException("deposit buckets");
        t.memory[1] = new ItemStack(Items.apple);
        p.mainInventory[9] = new ItemStack(Items.apple, 32);
        p.mainInventory[0] = new ItemStack(Items.apple, 3);
        if (StoreTransfer.execute(t, p, true, true) != 32 || t.count(1) != 32 || p.mainInventory[0].stackSize != 3)
            throw new IllegalStateException("memory / hotbar");
        if (StoreTransfer.execute(t, p, false, true) != 32 || p.mainInventory[0].stackSize != 35)
            throw new IllegalStateException("matching hotbar");
        t.put(0, new ItemStack(Items.apple), 2048);
        p.mainInventory[0] = null;
        if (StoreTransfer.execute(t, p, false, false) != 1728 || t.count(0) != 320)
            throw new IllegalStateException("full transfer");
        org.apache.logging.log4j.LogManager.getLogger("GTNHThing/Storage")
            .info(
                "Transfer pass: {} 81->1, cap 256, memory, hotbar, 2048->1728+320",
                Item.itemRegistry.getNameForObject(bucket));
    }

    private static void checkAutomation() {
        var side = net.minecraftforge.common.util.ForgeDirection.DOWN;
        StoreTile source = new StoreTile(0, 3), sink = new StoreTile(1, 3);
        source.upgrades[0] = sink.upgrades[0] = new ItemStack(StoreRegistry.STACK[2]);
        ItemStack apples = new ItemStack(Items.apple, 256);
        apples.setTagCompound(new NBTTagCompound());
        apples.getTagCompound()
            .setInteger("CountTest", 42);
        source.put(0, apples, 256);
        var transfer = new com.gtnewhorizon.gtnhlib.item.ItemTransfer();
        transfer.source(source, side);
        transfer.sink(sink, side);
        transfer.setSourceSlots(0);
        transfer.setSinkSlots(0);
        transfer.setMaxItemsPerTransfer(256);
        transfer.setMaxSinkSlotStackSize(100);
        if (transfer.transfer() != 100 || source.count(0) != 156
            || sink.count(0) != 100
            || source.getStackInSlot(0).stackSize != 64
            || !StoreTile.same(apples, source.automationStack(0))) {
            throw new IllegalStateException("Automation count / partial rollback");
        }
        transfer.setMaxItemsPerTransfer(64);
        transfer.setMaxSinkSlotStackSize(256);
        if (transfer.transfer() != 156 || source.count(0) != 0
            || sink.count(0) != 256
            || !StoreTile.same(apples, sink.automationStack(0))) {
            throw new IllegalStateException("Automation large transfer budget");
        }
        int simulated = StoreAutomation.insert(source, apples, side.ordinal(), true);
        if (simulated != 256 || source.count(0) != 0 || source.automationStack(0) != null) {
            throw new IllegalStateException("Automation simulation mutated stock");
        }
        org.apache.logging.log4j.LogManager.getLogger("GTNHThing/Storage")
            .info("Automation pass: 256 items, partial rollback, slot limit, tags and simulation");
    }

    private static void checkPackedStorage() {
        StoreTile chest = new StoreTile(0, 3), barrel = new StoreTile(1, 3);
        if (StoreRegistry.tape.getMaxDamage() != 8 || StoreTravel.tapeCost(chest) != 1
            || StoreTravel.tapeCost(barrel) != 1
            || StoreTravel.shouldDropPacked(chest, true)) {
            throw new IllegalStateException("Packing tape defaults");
        }
        chest.shape(1, false);
        chest.upgrades[0] = new ItemStack(StoreRegistry.STACK[2]);
        chest.put(chest.size() - 1, new ItemStack(Items.apple), 256);
        if (StoreTravel.tapeCost(chest) != 2 || StoreTravel.shouldDropPacked(chest, false)
            || !StoreTravel.shouldDropPacked(chest, true))
            throw new IllegalStateException("Packing double chest policy");
        chest.packed = true;
        NBTTagCompound tag = new NBTTagCompound();
        chest.writeToNBT(tag);
        StoreTile restored = new StoreTile(0, 3);
        restored.readFromNBT(tag);
        int slot = restored.size() - 1;
        if (!restored.packed || restored.count(slot) != 256
            || restored.automationStack(slot) != null
            || restored.getStackInSlot(slot) != null
            || restored.upgrades[0] == null
            || !StoreTravel.shouldDropPacked(restored, false))
            throw new IllegalStateException("Sealed chest persistence");
        tag.removeTag("Packed");
        restored.readFromNBT(tag);
        if (restored.packed || restored.automationStack(slot).stackSize != 256)
            throw new IllegalStateException("Unwrapped storage persistence");
        org.apache.logging.log4j.LogManager.getLogger("GTNHThing/Storage")
            .info("Packing pass: tape costs, single/double policy, sealed automation and 256-item NBT round trip");
    }

    private static void checkQuickCraft() {
        StoreTile tile = new StoreTile(0, 3);
        ItemStack held = new ItemStack(Items.apple, 26);
        int[] slots = java.util.stream.IntStream.range(0, 12)
            .toArray();
        int moved = StorePacking.spread(tile, held, slots, false);
        if (moved != 24 || held.stackSize - moved != 2) throw new IllegalStateException("Quick craft remainder");
        for (int id : slots) if (tile.count(id) != 2) throw new IllegalStateException("Quick craft slot share");
        tile.put(0, held, 63);
        tile.put(1, new ItemStack(Items.stick), 1);
        if (StorePacking.spread(tile, held, new int[] { 0, 1, 2 }, false) != 9 || tile.count(0) != 64
            || tile.count(1) != 1
            || tile.count(2) != 10) throw new IllegalStateException("Quick craft capped / rejected");
        if (StorePacking.spread(tile, held, new int[] { 3, 4, 5 }, true) != 3 || tile.count(3) != 3)
            throw new IllegalStateException("Quick craft right click");
        ItemStack packed = new ItemStack(StoreRegistry.BOX[0][3]);
        NBTTagCompound tag = new NBTTagCompound();
        tag.setString("StoreCargo", "render-check");
        packed.setTagCompound(tag);
        if (StoreItemBlock.isDoubleChest(packed)) throw new IllegalStateException("Single chest item model");
        for (int seam : new int[] { -1, 1 }) {
            tag.setInteger("Seam", seam);
            if (!StoreItemBlock.isDoubleChest(packed)) throw new IllegalStateException("Double chest item model");
        }
        org.apache.logging.log4j.LogManager.getLogger("GTNHThing/Storage")
            .info(
                "Quick craft pass: 26 / 12, cursor remainder, cap, rejected slot, right click and double chest item flags");
    }

    private static void checkPairs() {
        for (int tier = 0; tier < 6; tier++)
            for (int dir : new int[] { -1, 1 }) for (boolean lost : new boolean[] { false, true }) {
                StoreTile a = new StoreTile(0, tier), b = new StoreTile(0, tier);
                int n = a.size();
                a.install(new ItemStack(StoreRegistry.STACK[5]));
                a.put(0, new ItemStack(Items.apple), 1024);
                a.shape(dir, false);
                b.shape(-dir, true);
                if (a.size() != 2 * n || b.size() != 0 || a.swapCard(0, new ItemStack(StoreRegistry.STACK[0])) != null)
                    throw new IllegalStateException("pair capacity");
                int last = 2 * n - 1;
                a.put(last, new ItemStack(Items.iron_ingot), 2048);
                a.memory[last] = new ItemStack(Items.iron_ingot);
                a.pinned.set(last);
                NBTTagCompound tag = new NBTTagCompound();
                a.writeToNBT(tag);
                StoreTile restored = new StoreTile();
                restored.readFromNBT(tag);
                if (restored.size() != 2 * n || restored.count(last) != 2048 || restored.seam != dir)
                    throw new IllegalStateException("pair reload");
                StorePair.separate(restored, b, lost);
                StoreTile kept = lost ? b : restored;
                if (restored.count(0) != 1024 || b.count(n - 1) != 2048
                    || b.memory[n - 1] == null
                    || !b.pinned.get(n - 1)
                    || restored.count(last) != 0
                    || kept.upgrades[0] == null
                    || (lost ? restored : b).upgrades[0] != null
                    || restored.size() != n
                    || b.size() != n) throw new IllegalStateException("pair split");
                if (kept.swapCard(0, new ItemStack(StoreRegistry.STACK[5])) == null)
                    throw new IllegalStateException("upgrade swap");
            }
        org.apache.logging.log4j.LogManager.getLogger("GTNHThing/Storage")
            .info("Pair storage pass: 24 shapes, NBT, split, upgrade limits");
    }

    private static void checkDoubleProtocol() {
        for (int n : new int[] { 27, 54, 90, 132, 162, 216, 264 }) {
            StoreOrder sent = new StoreOrder(), received = new StoreOrder();
            sent.order = new int[n];
            for (int i = 0; i < n; i++) sent.order[i] = n - 1 - i;
            io.netty.buffer.ByteBuf buf = io.netty.buffer.Unpooled.buffer();
            try {
                sent.toBytes(buf);
                received.fromBytes(buf);
                if (!Arrays.equals(sent.order, received.order) || StoreProtocol.highBase(n) < n)
                    throw new IllegalStateException("slot protocol");
                StoreMemory sample = new StoreMemory(), decoded = new StoreMemory();
                sample.slot = n - 1;
                sample.sample = new ItemStack(Items.apple);
                buf.clear();
                sample.toBytes(buf);
                decoded.fromBytes(buf);
                if (decoded.slot != n - 1 || !StoreTile.same(decoded.sample, sample.sample))
                    throw new IllegalStateException("memory protocol");
            } finally {
                buf.release();
            }
        }
        org.apache.logging.log4j.LogManager.getLogger("GTNHThing/Storage")
            .info("Double chest protocol pass: 264 slots, memory index 263");
    }

    private static void checkCompletion() {
        StoreMenu menu = menu(0);
        StoreTile t = menu.tile;
        ItemStack feed = new ItemStack(StoreRegistry.modules[7]);
        if (!t.install(feed) || StoreUpgrades.hungry(feed, 1, 8, false)
            || !StoreUpgrades.hungry(feed, 1, 8, true)
            || !StoreUpgrades.hungry(feed, 4, 8, false)) throw new IllegalStateException("feeding default");
        StoreUpgrades.cycle(feed, StoreUpgrades.HUNGER);
        StoreUpgrades.cycle(feed, StoreUpgrades.HURT);
        if (StoreUpgrades.hungry(feed, 7, 8, true) || !StoreUpgrades.hungry(feed, 8, 8, false))
            throw new IllegalStateException("feeding full");
        ItemStack filter = new ItemStack(StoreRegistry.modules[1]), iron = new ItemStack(Items.iron_ingot);
        StoreUpgrades.cycle(filter, StoreUpgrades.FIELD_PRIMARY);
        StoreUpgrades.cycle(filter, StoreUpgrades.FIELD_PRIMARY);
        if (!StoreTags.edit(filter, StoreTags.ADD, 0, iron) || !StoreTags.matches(filter, iron)
            || !StoreTags.edit(filter, StoreTags.ANY, 0, null)
            || !StoreTags.matches(filter, iron)
            || !StoreTags.edit(filter, StoreTags.REMOVE, 0, null)
            || StoreTags.matches(filter, iron)) throw new IllegalStateException("ore tags");
        t.memory[1] = iron.copy();
        t.pinned.set(1);
        NBTTagCompound tag = StoreSettings.snapshot(menu, false);
        tag.setByteArray("bytes", new byte[] { -1, 0, 2 });
        tag.setIntArray("ints", new int[] { 3, -5 });
        tag.setString("label", "a\\\"b");
        NBTTagCompound parsed = StoreSnbt.read(StoreSnbt.encode(tag));
        if (!tag.equals(parsed) || !StoreSettings.restore(t, parsed))
            throw new IllegalStateException("template round trip");
        ItemStack v = new ItemStack(StoreRegistry.modules[6]);
        StoreUpgrades.setFilter(v, 0, iron);
        StoreUpgrades.cycle(v, StoreUpgrades.FIELD_GUI);
        StoreUpgrades.cycle(v, StoreUpgrades.FIELD_VOID);
        t.install(v);
        t.put(0, iron, 62);
        if (StoreClick.apply(menu, 0, StoreTile.copy(iron, 8), false, false) != null || t.count(0) != 64)
            throw new IllegalStateException("void cursor");
        if (StorePacking.spread(t, StoreTile.copy(iron, 8), new int[] { 0, 1 }, false) != 8 || t.count(0) != 64
            || t.count(1) != 4) throw new IllegalStateException("void spread");
        var seen = new java.util.IdentityHashMap<net.minecraft.inventory.IInventory, Boolean>();
        if (StoreBus.stationMembers(t, false, seen)
            .size() != 1
            || !StoreBus.stationMembers(t, false, seen)
                .isEmpty())
            throw new IllegalStateException("station dedup");
        org.apache.logging.log4j.LogManager.getLogger("GTNHThing/Storage")
            .info("Completion pass: feeding, ores, SNBT, void cursor/spread, station dedup");
    }

    private static void checkVoid() {
        StoreTile tile = new StoreTile(0, 0);
        ItemStack apple = new ItemStack(Items.apple, 12);
        if (!tile.install(new ItemStack(StoreRegistry.modules[6]))) throw new IllegalStateException("void install");
        ItemStack u = tile.upgrades[0];
        if (tile.disposal(apple, false) != -1 || !StoreUpgrades.setFilter(u, 15, apple)
            || tile.disposal(apple, true) != -1
            || tile.disposal(apple, false) != 0) throw new IllegalStateException("void default");
        if (tile.insert(apple, false) != 12 || tile.count(0) != 0 || tile.insert(apple) != 12 || tile.count(0) != 12)
            throw new IllegalStateException("void paths");
        StoreUpgrades.cycle(u, StoreUpgrades.FIELD_GUI);
        StoreUpgrades.cycle(u, StoreUpgrades.FIELD_VOID);
        tile.put(0, apple, 60);
        if (tile.insert(apple) != 12 || tile.count(0) != 64 || tile.count(1) != 0)
            throw new IllegalStateException("slot overflow");
        StoreUpgrades.cycle(u, StoreUpgrades.FIELD_VOID);
        if (tile.insert(apple) != 12 || tile.count(1) != 12) throw new IllegalStateException("storage overflow");
        StoreUpgrades.change(tile, 0, 0);
        if (tile.disposal(apple, false) != -1) throw new IllegalStateException("void switch");
        org.apache.logging.log4j.LogManager.getLogger("GTNHThing/Storage")
            .info("Void pass: default, GUI, automatic, overflow, switch");
    }

    private static void checkUpgradePanels() {
        StoreTile t = new StoreTile(1, 5);
        if (!t.install(new ItemStack(StoreRegistry.modules[1]))) throw new IllegalStateException("upgrade install");
        ItemStack filter = t.upgrades[0];
        if (StoreUpgrades.panel(filter) != StoreUpgrades.PANEL_FILTER || StoreUpgrades.filterSlots(filter) != 16
            || StoreUpgrades.slotsPerRow(filter) != 4) throw new IllegalStateException("filter layout");
        ItemStack iron = new ItemStack(Items.iron_ingot), apple = new ItemStack(Items.apple),
            gold = new ItemStack(Items.gold_ingot);
        if (!StoreUpgrades.setFilter(filter, 0, iron) || StoreUpgrades.setFilter(filter, 1, iron)
            || !StoreUpgrades.setFilter(filter, 1, apple)
            || !StoreUpgrades.setFilter(filter, 1, null)
            || StoreUpgrades.filter(filter, 1) != null) throw new IllegalStateException("filter slots");
        if (t.permits(iron, true) || !t.permits(apple, true) || !t.permits(gold, true))
            throw new IllegalStateException("block list");
        t.put(3, iron, 5);
        t.memory[4] = apple.copy();
        StoreUpgrades.cycle(filter, StoreUpgrades.FIELD_TYPE);
        if (StoreUpgrades.type(filter) != StoreUpgrades.STORAGE || !t.permits(iron, true)
            || !t.permits(apple, true)
            || t.permits(gold, true)) throw new IllegalStateException("storage filter");
        StoreUpgrades.cycle(filter, StoreUpgrades.FIELD_TYPE);
        if (StoreUpgrades.type(filter) != StoreUpgrades.ALLOW || !t.permits(iron, true) || t.permits(apple, true))
            throw new IllegalStateException("allow list");
        StoreUpgrades.cycle(filter, StoreUpgrades.FIELD_DIRECTION);
        if (StoreUpgrades.direction(filter) != 1 || t.permits(apple, true) || !t.permits(apple, false))
            throw new IllegalStateException("input direction");
        StoreUpgrades.cycle(filter, StoreUpgrades.FIELD_PRIMARY);
        if (StoreUpgrades.primary(filter) != 1 || !StoreUpgrades.matches(t, filter, new ItemStack(Items.iron_sword))
            || StoreUpgrades.matches(t, filter, new ItemStack(StoreRegistry.magnet)))
            throw new IllegalStateException("mod match");
        NBTTagCompound n = new NBTTagCompound();
        t.writeToNBT(n);
        StoreTile copy = new StoreTile();
        copy.readFromNBT(n);
        ItemStack restored = copy.upgrades[0];
        if (restored == null || StoreUpgrades.type(restored) != StoreUpgrades.ALLOW
            || StoreUpgrades.direction(restored) != 1
            || StoreUpgrades.primary(restored) != 1
            || !StoreTile.same(StoreUpgrades.filter(restored, 0), iron)
            || StoreUpgrades.filter(restored, 1) != null) throw new IllegalStateException("upgrade NBT");
        StoreUpgrade message = new StoreUpgrade(), decoded = new StoreUpgrade();
        message.window = 2;
        message.upgrade = 1;
        message.action = StoreUpgrade.ACTION_FILTER;
        message.field = 3;
        message.value = 7;
        message.stack = iron.copy();
        io.netty.buffer.ByteBuf buf = io.netty.buffer.Unpooled.buffer();
        try {
            message.toBytes(buf);
            decoded.fromBytes(buf);
        } finally {
            buf.release();
        }
        if (decoded.window != 2 || decoded.upgrade != 1
            || decoded.action != StoreUpgrade.ACTION_FILTER
            || decoded.field != 3
            || decoded.value != 7
            || !StoreTile.same(decoded.stack, iron)) throw new IllegalStateException("upgrade protocol");
        org.apache.logging.log4j.LogManager.getLogger("GTNHThing/Storage")
            .info("Upgrade panels pass: filter slots, allow/block/storage, direction, mod match, NBT restore");
    }

    private static StoreMenu menu(int cards) {
        StoreTile t = new StoreTile(0, 5);
        for (int i = 0; i < cards; i++) t.upgrades[i] = new ItemStack(StoreRegistry.STACK[5]);
        return new StoreMenu(new InventoryPlayer(null), t, new NBTTagCompound());
    }

    private static boolean testRecipe(IRecipe recipe, Object[] input) {
        InventoryCrafting grid = new InventoryCrafting(new Container() {

            @Override
            public boolean canInteractWith(EntityPlayer p) {
                return true;
            }
        }, 3, 3);
        for (int i = 0; i < input.length; i++) {
            Object part = input[i];
            if (part == null) continue;
            if (part instanceof List<?>alternatives) {
                if (alternatives.isEmpty()) return false;
                part = alternatives.get(0);
            }
            ItemStack sample = ((ItemStack) part).copy();
            if (sample.getItemDamage() == OreDictionary.WILDCARD_VALUE) sample.setItemDamage(0);
            grid.setInventorySlotContents(
                input.length == 4 && recipe instanceof ShapedOreRecipe ? i / 2 * 3 + i % 2 : i,
                sample);
        }
        if (!recipe.matches(grid, null)) return false;
        ItemStack expected = recipe.getRecipeOutput();
        ItemStack actual = CraftingManager.getInstance()
            .findMatchingRecipe(grid, null);
        return ItemStack.areItemStacksEqual(actual, expected);
    }
}
