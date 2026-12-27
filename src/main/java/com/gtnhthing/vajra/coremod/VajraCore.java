package com.gtnhthing.vajra.coremod;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.annotation.Nullable;

import com.gtnewhorizon.gtnhmixins.IEarlyMixinLoader;

import cpw.mods.fml.relauncher.IFMLLoadingPlugin;

/**
 * 金刚杵的 mixin 入口。early 阶段把 {@code MixinBlock} 打进
 * {@code net.minecraft.block.Block#getPlayerRelativeBlockHardness}：这是客户端
 * （PlayerControllerMP）与服务端（ItemInWorldManager）计算挖掘进度的共同入口，
 * 也是 hardness&lt;0 = 不可破坏 的硬门所在（ForgeHooks.blockStrength 直接返回 0）。
 * 必须在 early 阶段注入 —— Block 在游戏启动初期就已加载，late mixin 赶不上。
 */
@IFMLLoadingPlugin.Name("VajraCore")
@IFMLLoadingPlugin.MCVersion("1.7.10")
@IFMLLoadingPlugin.TransformerExclusions("com.gtnhthing.vajra.coremod.VajraCore")
public class VajraCore implements IFMLLoadingPlugin, IEarlyMixinLoader {

    @Override
    public String[] getASMTransformerClass() {
        return new String[0];
    }

    @Nullable
    @Override
    public String getModContainerClass() {
        return null;
    }

    @Nullable
    @Override
    public String getSetupClass() {
        return null;
    }

    @Override
    public void injectData(Map<String, Object> data) {}

    @Nullable
    @Override
    public String getAccessTransformerClass() {
        return null;
    }

    @Override
    public String getMixinConfig() {
        return "mixins.gtnhthing.early.json";
    }

    @Override
    public List<String> getMixins(Set<String> loadedCoreMods) {
        return Arrays
            .asList("MixinBlock", "MixinStorageHopper", "MixinStorageItemTransfer", "MixinPackedStoragePlacement");
    }
}
