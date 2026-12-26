package com.gtnhthing.network;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.inventory.Container;
import net.minecraft.nbt.NBTTagCompound;

import com.gtnhthing.container.ContainerWcwt;

import cpw.mods.fml.common.network.ByteBufUtils;
import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import io.netty.buffer.ByteBuf;

/**
 * One named action for whichever WCWT container the player has open: a name, an int and an optional
 * tag, which is all the management panel's buttons need (provider id in the tag, search word in the
 * tag, the int for the four switches).
 *
 * <p>
 * The handler refuses anything that is not a {@link ContainerWcwt}, so a stale screen cannot drive a
 * container it does not belong to.
 */
public class PacketWcwtAction implements IMessage {

    private String name = "";
    private int value;
    private NBTTagCompound tag;

    public PacketWcwtAction() {}

    public PacketWcwtAction(final String name, final int value, final NBTTagCompound tag) {
        this.name = name == null ? "" : name;
        this.value = value;
        this.tag = tag;
    }

    @Override
    public void fromBytes(final ByteBuf buf) {
        this.name = ByteBufUtils.readUTF8String(buf);
        this.value = buf.readInt();
        this.tag = ByteBufUtils.readTag(buf);
    }

    @Override
    public void toBytes(final ByteBuf buf) {
        ByteBufUtils.writeUTF8String(buf, this.name);
        buf.writeInt(this.value);
        ByteBufUtils.writeTag(buf, this.tag);
    }

    public static class Handler implements IMessageHandler<PacketWcwtAction, IMessage> {

        @Override
        public IMessage onMessage(final PacketWcwtAction message, final MessageContext ctx) {
            final EntityPlayerMP player = ctx.getServerHandler().playerEntity;
            if (player == null) {
                return null;
            }
            final Container open = player.openContainer;
            if (!(open instanceof ContainerWcwt container)) {
                return null;
            }
            final NBTTagCompound tag = message.tag;
            switch (message.name) {
                case "PatternManagement.Upload" -> container.uploadPattern(
                    tag == null ? -1 : tag.getLong("provider"),
                    tag == null ? "" : tag.getString("search"),
                    tag == null ? "" : tag.getString("key"));
                case "PatternManagement.UploadCache" -> container
                    .uploadCacheToProvider(tag == null ? -1 : tag.getLong("provider"));
                case "PatternManagement.OpenUi" -> container.openProviderUi(tag == null ? -1 : tag.getLong("provider"));
                case "PatternManagement.AutoUpload" -> container.setAutoUpload(message.value == 1);
                case "PatternManagement.Expand" -> container.setMgmtExpanded(message.value == 1);
                case "Crafting.ClearToPlayer" -> container.clearCraftingGridToPlayer();
                case "Settings.Restock" -> container.setRestockEnabled(message.value == 1);
                case "Settings.Magnet" -> container.setMagnetMode(message.value);
                case "Settings.PickBlock" -> container.setPickBlockEnabled(message.value == 1);
                case "Settings.CraftIfMissing" -> container.setCraftIfMissingEnabled(message.value == 1);
                // WTCT's three encoding switches.
                case "Settings.CircuitAlwaysOne" -> container.setCircuitAlwaysOne(message.value == 1);
                case "Settings.GtRecipeProbe" -> container.setGtRecipeProbe(message.value == 1);
                case "Settings.StashAmbiguous" -> container.setStashAmbiguousUpload(message.value == 1);
                case "Settings.HotIngotToCold" -> container.setHotIngotToCold(message.value == 1);
                // 1.21 MagnetMenu's five registered client actions, one for one.
                case "Magnet.TogglePickupMode" -> container.toggleMagnetPickupMode();
                case "Magnet.ToggleInsertMode" -> container.toggleMagnetInsertMode();
                case "Magnet.CopyUp" -> container.copyMagnetUp();
                case "Magnet.CopyDown" -> container.copyMagnetDown();
                case "Magnet.Switch" -> container.switchMagnetFilters();
                case "PatternManagement.Multiplier" -> container.applyPatternMultiplier(message.value);
                // 1.21's patternMultiplierApplyToEditorProcessing == false: the same batch operation,
                // but only over the pattern cache, leaving the pattern being written alone.
                case "PatternManagement.MultiplierCacheOnly" -> container.applyPatternMultiplier(message.value, false);
                case "PatternManagement.UndoUpload" -> container.undoLastUpload();
                case "PatternManagement.BatchSubstitution" -> container
                    .setCachedSubstitution(message.value == 1, tag != null && tag.getBoolean("be"));
                case "PatternManagement.Context" -> container.setUploadContext(
                    tag == null ? -1 : tag.getLong("provider"),
                    tag == null ? "" : tag.getString("search"),
                    tag == null ? "" : tag.getString("key"),
                    tag == null || tag.getBoolean("mapped"));
                default -> {}
            }
            return null;
        }
    }
}
