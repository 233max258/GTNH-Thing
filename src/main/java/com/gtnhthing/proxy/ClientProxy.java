package com.gtnhthing.proxy;

import cpw.mods.fml.common.Loader;

public class ClientProxy extends CommonProxy {

    /**
     * NEI resolves recipe-transfer handlers by exact screen class, so the WCWT has to hand it one;
     * without it the fill button stays disabled and reads "Mismatch Crafting Grid" instead. The
     * reference to the integration class sits inside the guard on purpose: {@code NeiIntegration}
     * implements a NEI interface and cannot even be loaded when NEI is absent.
     */
    @Override
    public void init() {
        super.init();
        new com.gtnhthing.vajra.proxy.VajraKeys().register();
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(this);
        cpw.mods.fml.common.FMLCommonHandler.instance()
            .bus()
            .register(this);
        com.gtnhthing.pigmee.client.PigmeeClient.register();
        com.gtnhthing.storage.StoreRenderer.register();
        com.gtnhthing.platform.PlatformClient.register();
        com.gtnhthing.blade.BladeInput.register();
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(new com.gtnhthing.storage.StoreTooltips());
        com.gtnhthing.client.WcwtKeys.register();
        if (Loader.isModLoaded("bogosorter")) {
            com.gtnhthing.integration.AltTransferClient.register();
        }
        if (Loader.isModLoaded("EnderIO")) {
            com.gtnhthing.eio.client.EioTuneKeys.register();
        }
        // 1.21's pick-block mixin: middle-click a block the player does not carry and the terminal
        // may pull it out of the network. Runs from the world, so it is not part of the GUI code.
        com.gtnhthing.client.WcwtPickBlockHandler.register();
        if (Boolean.getBoolean("wcwt.debug.tooltip")) com.gtnhthing.integration.TooltipProbe.register();
        if (Loader.isModLoaded("NotEnoughItems")) {
            com.gtnhthing.integration.NeiIntegration.register();
            // F over a hovered item fills the terminal search box - the 1.7.10 counterpart of the
            // fill-search hotkey the 1.21 screen listens for. Registered here so it applies to
            // every AE2 terminal, not only the WCWT one.
            com.gtnhthing.integration.NeiSearchFill.register();
            // The hammer next to NEI's "+": pulls a crafting recipe's materials out of the network
            // into the terminal's own 3x3. NEI's own button list is rebuilt through an event, so
            // this needs no mixin - see NeiHammerButtonHandler.
            com.gtnhthing.integration.NeiHammerButtonHandler.register();
            // The magnet filter page is a plain GuiContainer, so AE2's drag-n-drop never reaches it.
            com.gtnhthing.integration.NeiMagnetDrag.register();
            // The drive panel hangs exactly where NEI's item column is, so NEI hides that column
            // while the drive screen covers it - see NeiPanelAvoidance.
            com.gtnhthing.integration.NeiPanelAvoidance.register();
            com.gtnhthing.platform.PlatformInfo.register();
        }
    }

    @cpw.mods.fml.common.eventhandler.SubscribeEvent
    public void onConfigChanged(cpw.mods.fml.client.event.ConfigChangedEvent.OnConfigChangedEvent event) {
        if (com.gtnhthing.GTNHThing.MODID.equals(event.modID)) {
            com.gtnhthing.config.GTNHThingConfig.saveChanges();
        }
    }

    @cpw.mods.fml.common.eventhandler.SubscribeEvent
    public void syncNeiStock(cpw.mods.fml.common.gameevent.TickEvent.ClientTickEvent event) {
        if (event.phase == cpw.mods.fml.common.gameevent.TickEvent.Phase.END && Loader.isModLoaded("NotEnoughItems")) {
            com.gtnhthing.integration.NeiNetworkAccess.tick();
        }
    }

    private boolean terminalWarmed;
    private long previousFrame;
    private int joinFrames;
    private boolean inWorld;
    private String previousScreen;

    /** Separate menu/world loading gaps from the terminal's own first-draw timer. */
    @cpw.mods.fml.common.eventhandler.SubscribeEvent
    public void measureJoin(cpw.mods.fml.common.gameevent.TickEvent.RenderTickEvent event) {
        if (event.phase != cpw.mods.fml.common.gameevent.TickEvent.Phase.START) return;
        final net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getMinecraft();
        final boolean playing = mc.theWorld != null;
        if (playing && !this.inWorld) this.joinFrames = 180;
        this.inWorld = playing;
        if (playing && this.joinFrames <= 0) {
            this.previousFrame = 0;
            return;
        }
        if (playing) this.joinFrames--;
        final long now = System.nanoTime();
        final String screen = mc.currentScreen == null ? "world"
            : mc.currentScreen.getClass()
                .getSimpleName();
        if (this.previousFrame != 0 && now - this.previousFrame > 250_000_000L) {
            org.apache.logging.log4j.LogManager.getLogger("GTNHThing/WCWT")
                .info(
                    "[WCWT] join frame gap {} ms: {} -> {}",
                    (now - this.previousFrame) / 1_000_000L,
                    this.previousScreen,
                    screen);
        }
        this.previousFrame = now;
        this.previousScreen = screen;
    }

    @cpw.mods.fml.common.eventhandler.SubscribeEvent
    public void warmTerminal(net.minecraftforge.client.event.GuiOpenEvent event) {
        if (this.terminalWarmed || !(event.gui instanceof net.minecraft.client.gui.GuiMainMenu)) {
            return;
        }
        this.terminalWarmed = true;
        com.gtnhthing.client.gui.GuiWcwt.warmClientResources();
    }

    /**
     * Machine recipes have to wait for post-init: their overlay idents come from GT's recipe
     * categories, and that registry is still empty while {@code init} runs.
     */
    @Override
    public void postInit() {
        super.postInit();
        if (Loader.isModLoaded("bogosorter")) com.gtnhthing.storage.StoreBogo.register();
        if (Loader.isModLoaded("NotEnoughItems")) {
            com.gtnhthing.integration.NeiIntegration.registerProcessing();
            if (Loader.isModLoaded("BambooMod")) com.gtnhthing.integration.BambooNei.register();
        }
    }
}
