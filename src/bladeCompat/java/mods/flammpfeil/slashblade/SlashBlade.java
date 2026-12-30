package mods.flammpfeil.slashblade;

import java.util.LinkedHashMap;
import java.util.Map;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.crafting.IRecipe;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.FMLLog;
import cpw.mods.fml.common.Mod;
import cpw.mods.fml.common.event.*;
import cpw.mods.fml.common.eventhandler.EventBus;
import cpw.mods.fml.common.registry.GameRegistry;
import mods.flammpfeil.slashblade.named.event.LoadEvent;
import mods.flammpfeil.slashblade.stats.AchievementList;
import mods.flammpfeil.slashblade.util.SlashBladeAchievementCreateEvent;

/** Embedded legacy namespace for existing worlds. */
@Mod(
    modid = SlashBlade.modid,
    name = "GTNH Thing | SlashBlade",
    version = "0.0.1",
    dependencies = "required-after:gtnhthing")
public class SlashBlade {

    public static final String modid = "flammpfeil.slashblade";
    public static final EventBus InitEventBus = new EventBus();
    public static final SlashBladeTab tab = SlashBladeTab.get();
    public static ItemSlashBladeNamed bladeNamed;
    public static ItemSlashBlade weapon;
    public static ItemSlashBladeWrapper wrapBlade;
    public static Item proudSoul;
    private static final Map<String, IRecipe> recipes = new LinkedHashMap<>();

    @Mod.EventHandler
    public void prepare(FMLPreInitializationEvent event) {
        net.minecraftforge.oredict.RecipeSorter.register(
            "flammpfeil.slashblade:awaked",
            RecipeAwakeBlade.class,
            net.minecraftforge.oredict.RecipeSorter.Category.SHAPED,
            "after:minecraft:shaped before:minecraft:shapeless");
        bladeNamed = new ItemSlashBladeNamed(Item.ToolMaterial.IRON, 4);
        wrapBlade = new ItemSlashBladeWrapper();
        GameRegistry.registerItem(wrapBlade.setUnlocalizedName("flammpfeil.slashblade.wrap"), "slashbladeWrapper");
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(this);
        weapon = new ItemSlashBlade(Item.ToolMaterial.IRON, 4);
        GameRegistry.registerItem(bladeNamed.setUnlocalizedName("flammpfeil.slashblade.named"), "slashbladeNamed");
        GameRegistry.registerItem(weapon.setUnlocalizedName("flammpfeil.slashblade"), "slashblade");
        proudSoul = new Item().setHasSubtypes(true)
            .setUnlocalizedName("flammpfeil.slashblade.proudsoul")
            .setTextureName("flammpfeil.slashblade:proudsoul");
        GameRegistry.registerItem(proudSoul, "proudsoul");
        String[] keys = { "ingot_bladesoul", "sphere_bladesoul" };
        for (int i = 1; i <= keys.length; ++i) {
            ItemStack soul = com.gtnhthing.blade.BladeSupplies.stack(i + 1);
            soul.setRepairCost(-25 * i);
            GameRegistry.registerCustomItemStack(keys[i - 1], soul);
        }
        FMLCommonHandler.instance()
            .bus()
            .register(new AchievementList());
    }

    @Mod.EventHandler
    public void init(FMLInitializationEvent event) {
        ItemStack yamato = GameRegistry.findItemStack("gtnhthing", "blade_yamato", 1);
        if (yamato == null) throw new IllegalStateException("Missing GTNH Thing Yamato");
        GameRegistry.registerCustomItemStack("flammpfeil.slashblade.named.yamato", yamato);
        GameRegistry.registerCustomItemStack(
            "flammpfeil.slashblade.named.muramasa",
            com.gtnhthing.blade.BladeItem.named("muramasa"));
        InitEventBus.post(new LoadEvent.InitEvent(event));
        if (cpw.mods.fml.common.Loader.isModLoaded("mrblade")) {
            int id = 10;
            for (String simple : new String[] { "EntityBloodRev", "EntityHighEnergyParticleFlow", "EntityCraftRev",
                "EntityKineitcImpact" }) {
                try {
                    Class<? extends net.minecraft.entity.Entity> type = Class
                        .forName("net.lrsoft.mrblade.entity." + simple, false, getClass().getClassLoader())
                        .asSubclass(net.minecraft.entity.Entity.class);
                    cpw.mods.fml.common.registry.EntityRegistry
                        .registerModEntity(type, "TR" + simple, id++, this, 64, 1, true);
                } catch (ClassNotFoundException x) {
                    throw new IllegalStateException(simple, x);
                }
            }
            cpw.mods.fml.common.registry.EntityRegistry.registerModEntity(
                mods.flammpfeil.slashblade.entity.EntityWitherSword.class,
                "TRWitherSword",
                id,
                this,
                64,
                1,
                true);
            if (event.getSide()
                .isClient()) registerSwords();
        }
        mods.flammpfeil.slashblade.specialeffect.SpecialEffects.init();
    }

    @Mod.EventHandler
    public void finish(FMLPostInitializationEvent event) {
        InitEventBus.post(new LoadEvent.PostInitEvent(event));
        InitEventBus.post(new SlashBladeAchievementCreateEvent());
        GtnhLocalizedRecipes.apply();
        for (String key : ItemSlashBladeNamed.NamedBlades) {
            ItemStack result = getCustomBlade(key);
            if (result == null) throw new IllegalStateException("Unresolved blade: " + key);
            if (result.getItem() instanceof ItemSlashBladeNamed && event.getSide()
                .isClient()) skin(result);
            FMLLog.info("[BladeCompat] %s -> %s %s", key, result.getUnlocalizedName(), result.getTagCompound());
            if (Boolean.getBoolean("gtnhthing.checkBlade") && result.getItem()
                .getClass()
                .getName()
                .startsWith("net.lrsoft.mrblade.")) TRChecks.verify(key, result.copy());
            if (Boolean.getBoolean("gtnhthing.checkBlade") && key.endsWith(".murasamablade")) checkRF(result.copy());
        }
        FMLLog.info("[BladeCompat] named=%d recipeKeys=%d", ItemSlashBladeNamed.NamedBlades.size(), recipes.size());
    }

    @cpw.mods.fml.relauncher.SideOnly(cpw.mods.fml.relauncher.Side.CLIENT)
    private static void skin(ItemStack s) {
        com.gtnhthing.blade.BladeRenderer.registerSkin(
            s,
            ItemSlashBlade.ModelName.get(s.getTagCompound()),
            ItemSlashBlade.TextureName.get(s.getTagCompound()));
    }

    @cpw.mods.fml.common.eventhandler.SubscribeEvent(priority = cpw.mods.fml.common.eventhandler.EventPriority.LOWEST)
    public void drive(net.minecraftforge.event.entity.EntityJoinWorldEvent e) {
        if (e.entity instanceof EntityDrive) {
            e.setCanceled(true);
            ((EntityDrive) e.entity).submit();
        }
    }

    private static void checkRF(ItemStack sample) {
        com.gtnhthing.blade.BladeCombat.verifyOverSlash(sample.copy());
        cofh.api.energy.IEnergyContainerItem rf = (cofh.api.energy.IEnergyContainerItem) sample.getItem();
        int before = rf.getEnergyStored(sample), amount = rf.receiveEnergy(sample, 2000000, true);
        if (amount <= 0 || rf.getEnergyStored(sample) != before
            || rf.receiveEnergy(sample, 2000000, false) != amount
            || rf.getEnergyStored(sample) != before + amount
            || rf.extractEnergy(sample, 100, true) != 100
            || rf.getEnergyStored(sample) != before + amount
            || rf.extractEnergy(sample, 100, false) != 100
            || rf.getEnergyStored(sample) != before + amount - 100) throw new IllegalStateException("RF accounting");
        for (int rank = 0; rank <= 7; rank++) if (com.gtnhthing.blade.BladeItem.slashColor(sample, rank) != 0xFF2400)
            throw new IllegalStateException("Murasama color");
        FMLLog.info("[BladeCompat] Murasama scarlet #FF2400 ranks 0-7 PASS");
        String art = ((ItemSlashBlade) sample.getItem()).addonArt(sample);
        if (!"overslash".equals(art) || rf.getMaxEnergyStored(sample) != 2000000)
            throw new IllegalStateException("RF definition");
        FMLLog.info(
            "[BladeCompat] Murasama RF PASS: %s capacity=%d transfer=%d durability=%d",
            art,
            rf.getMaxEnergyStored(sample),
            amount,
            sample.getMaxDamage());
        for (Object obj : net.minecraft.item.crafting.CraftingManager.getInstance()
            .getRecipeList()) {
            if (!obj.getClass()
                .getName()
                .endsWith(".RecipeAwakeBladeRf")) continue;
            RecipeAwakeBlade recipe = (RecipeAwakeBlade) obj;
            net.minecraft.inventory.InventoryCrafting grid = new net.minecraft.inventory.InventoryCrafting(
                new net.minecraft.inventory.Container() {

                    public boolean canInteractWith(net.minecraft.entity.player.EntityPlayer p) {
                        return false;
                    }
                },
                3,
                3);
            Object[] inputs = recipe.getInput();
            for (int i = 0; i < 9; i++)
                if (inputs[i] != null) grid.setInventorySlotContents(i, ((ItemStack) inputs[i]).copy());
            ItemStack base = com.gtnhthing.blade.BladeItem.named("muramasa");
            ItemSlashBlade.getItemTagCompound(base)
                .setInteger("ProudSoul", 321);
            grid.setInventorySlotContents(4, base);
            boolean ok = recipe.matches(grid, null);
            ItemStack out = ok ? recipe.getCraftingResult(grid) : null;
            grid.setInventorySlotContents(6, com.gtnhthing.blade.BladeSupplies.stack(3));
            FMLLog.info(
                "[BladeCompat] Murasama recipe: matches=%s rejectsPlain=%s inherits=%s",
                ok,
                !recipe.matches(grid, null),
                out != null && out.getItem() == sample.getItem()
                    && out.getTagCompound()
                        .getInteger("ProudSoul") == 321);
        }
    }

    @cpw.mods.fml.relauncher.SideOnly(cpw.mods.fml.relauncher.Side.CLIENT)
    private static void registerSwords() {
        cpw.mods.fml.client.registry.RenderingRegistry.registerEntityRenderingHandler(
            mods.flammpfeil.slashblade.entity.EntityPhantomSwordBase.class,
            new mods.flammpfeil.slashblade.client.renderer.RenderPhantomSwordBase());
    }

    public static ItemStack getCustomBlade(String key) {
        int colon = key.indexOf(':');
        return getCustomBlade(colon < 0 ? modid : key.substring(0, colon), key.substring(colon + 1));
    }

    public static ItemStack getCustomBlade(String domain, String name) {
        ItemStack s = GameRegistry.findItemStack(domain, name, 1);
        return s == null ? null : s.copy();
    }

    private static final java.util.Set<Class<?>> sorted = new java.util.HashSet<>();

    private static void verifyKirisaya(IRecipe recipe) {
        net.minecraft.inventory.InventoryCrafting grid = new net.minecraft.inventory.InventoryCrafting(
            new net.minecraft.inventory.Container() {

                public boolean canInteractWith(net.minecraft.entity.player.EntityPlayer p) {
                    return false;
                }
            },
            3,
            3);
        Object[] inputs = ((RecipeAwakeBlade) recipe).getInput();
        for (int i = 0; i < 9; i++) grid.setInventorySlotContents(i, ((ItemStack) inputs[i]).copy());
        ItemStack req = getCustomBlade("flammpfeil.slashblade.named.kirisaya.reqired");
        grid.setInventorySlotContents(4, req);
        boolean matches = recipe.matches(grid, null);
        ItemStack output = matches ? recipe.getCraftingResult(grid) : null;
        ItemSlashBlade.KillCount.set(req.getTagCompound(), 999);
        boolean rejected = !recipe.matches(grid, null);
        FMLLog.info(
            "[BladeCompat] Kirisaya grid matches=%s rejects999=%s output=%s",
            matches,
            rejected,
            output == null ? "none" : output.getTagCompound());
    }

    public static void addRecipe(String key, IRecipe recipe) {
        if (Boolean.getBoolean("gtnhthing.checkBlade") && key.equals("kirisaya")) verifyKirisaya(recipe);
        if (recipe instanceof RecipeAwakeBlade && recipe.getClass() != RecipeAwakeBlade.class
            && sorted.add(recipe.getClass()))
            net.minecraftforge.oredict.RecipeSorter.register(
                "bladecompat:" + recipe.getClass()
                    .getName(),
                recipe.getClass(),
                net.minecraftforge.oredict.RecipeSorter.Category.SHAPED,
                "after:flammpfeil.slashblade:awaked before:minecraft:shapeless");
        GameRegistry.addRecipe(recipe);
        recipes.put(key, recipe);
    }
}
