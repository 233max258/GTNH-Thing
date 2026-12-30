package com.gtnhthing.blade;

import net.minecraft.entity.player.EntityPlayerMP;

import com.gtnewhorizon.gtnhlib.util.ServerThreadUtil;

import cpw.mods.fml.common.network.ByteBufUtils;
import cpw.mods.fml.common.network.NetworkRegistry;
import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import cpw.mods.fml.common.network.simpleimpl.SimpleNetworkWrapper;
import cpw.mods.fml.relauncher.Side;
import io.netty.buffer.ByteBuf;

public final class BladePackets implements IMessage {

    private static final SimpleNetworkWrapper NET = NetworkRegistry.INSTANCE.newSimpleChannel("gtnhthing_blade");
    private int keys, slot;

    static void register() {
        NET.registerMessage(Input.class, BladePackets.class, 0, Side.SERVER);
        NET.registerMessage(Display.class, Snapshot.class, 1, Side.CLIENT);
        NET.registerMessage(ShowCut.class, Cut.class, 2, Side.CLIENT);
        NET.registerMessage(SwitchArt.class, SwitchArt.class, 3, Side.SERVER);
    }

    static void switchArt(int slot) {
        SwitchArt message = new SwitchArt();
        message.slot = slot;
        NET.sendToServer(message);
    }

    public static final class SwitchArt implements IMessage, IMessageHandler<SwitchArt, IMessage> {

        private int slot;

        @Override
        public void toBytes(ByteBuf buf) {
            buf.writeByte(slot);
        }

        @Override
        public void fromBytes(ByteBuf buf) {
            slot = buf.readUnsignedByte();
        }

        @Override
        public IMessage onMessage(SwitchArt message, MessageContext context) {
            EntityPlayerMP player = context.getServerHandler().playerEntity;
            ServerThreadUtil.addScheduledTask(() -> BladeCombat.switchArt(player, message.slot));
            return null;
        }
    }

    public static final class Cut implements IMessage {

        double x, y, z;
        float yaw, roll, size;
        int rank, color, dimension, life, started;
        boolean judgement;

        @Override
        public void toBytes(ByteBuf b) {
            b.writeBoolean(judgement)
                .writeInt(dimension)
                .writeDouble(x)
                .writeDouble(y)
                .writeDouble(z)
                .writeFloat(yaw)
                .writeFloat(roll)
                .writeFloat(size)
                .writeByte(rank)
                .writeInt(color)
                .writeByte(life);
        }

        @Override
        public void fromBytes(ByteBuf b) {
            judgement = b.readBoolean();
            dimension = b.readInt();
            x = b.readDouble();
            y = b.readDouble();
            z = b.readDouble();
            yaw = b.readFloat();
            roll = b.readFloat();
            size = b.readFloat();
            rank = b.readUnsignedByte();
            color = b.readInt();
            life = b.readUnsignedByte();
        }
    }

    public static final class ShowCut implements IMessageHandler<Cut, IMessage> {

        @Override
        public IMessage onMessage(Cut cut, MessageContext ctx) {
            net.minecraft.client.Minecraft.getMinecraft()
                .func_152344_a(() -> { BladeInput.cut(cut); });
            return null;
        }
    }

    static void slash(EntityPlayerMP p, int rank, float roll, float yawOffset, float lift, float size, int life) {
        Cut c = new Cut();
        net.minecraft.util.Vec3 look = p.getLookVec();
        c.dimension = p.dimension;
        c.x = p.posX + .3 * look.xCoord;
        c.y = p.posY + p.getEyeHeight() * .75 + .3 * look.yCoord + lift;
        c.z = p.posZ + .3 * look.zCoord;
        sendCut(p, c, rank, roll, yawOffset, size, life);
    }

    static void dimensionCut(EntityPlayerMP p, net.minecraft.util.Vec3 center, int rank, int seed) {
        Cut c = new Cut();
        c.dimension = p.dimension;
        c.x = center.xCoord;
        c.y = center.yCoord;
        c.z = center.zCoord;
        c.judgement = true;
        sendCut(p, c, rank, seed, -p.rotationYaw, 1, 10);
    }

    private static void sendCut(EntityPlayerMP p, Cut c, int rank, float roll, float yawOffset, float size, int life) {
        c.yaw = p.rotationYaw + yawOffset;
        c.roll = roll;
        c.size = size;
        c.rank = rank;
        c.life = life;
        c.color = c.judgement ? BladeItem.effectColor(p.getHeldItem()) : BladeItem.slashColor(p.getHeldItem(), rank);
        NET.sendToAllAround(c, new NetworkRegistry.TargetPoint(p.dimension, c.x, c.y, c.z, 64));
    }

    private int sequence;

    static void input(int keys, int slot, int sequence) {
        BladePackets packet = new BladePackets();
        packet.sequence = sequence;
        packet.keys = keys;
        packet.slot = slot;
        NET.sendToServer(packet);
    }

    @Override
    public void toBytes(ByteBuf buf) {
        buf.writeByte(keys)
            .writeByte(slot)
            .writeInt(sequence);
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        keys = buf.readUnsignedByte();
        slot = buf.readUnsignedByte();
        sequence = buf.readInt();
    }

    public static final class Input implements IMessageHandler<BladePackets, IMessage> {

        @Override
        public IMessage onMessage(BladePackets m, MessageContext ctx) {
            EntityPlayerMP p = ctx.getServerHandler().playerEntity;
            ServerThreadUtil.addScheduledTask(() -> BladeCombat.accept(p, m.slot, m.keys, m.sequence));
            return null;
        }
    }

    static void sync(EntityPlayerMP p, String name, int age, int points, int souls, int target, float[] swords,
        int sequence, float[] drives, boolean charged) {
        Snapshot s = new Snapshot();
        s.charged = charged;
        s.drives = drives;
        // Both arrays are relative to this exact server origin, not the local player's eye position.
        s.x = p.posX;
        s.y = p.posY;
        s.z = p.posZ;
        s.sequence = sequence;
        s.name = name;
        s.age = age;
        s.points = points;
        s.souls = souls;
        s.target = target;
        s.swords = swords;
        s.owner = p.getEntityId();
        s.slot = p.inventory.currentItem;
        NET.sendToAllAround(s, new NetworkRegistry.TargetPoint(p.dimension, p.posX, p.posY, p.posZ, 64));
    }

    static void off(EntityPlayerMP p) {
        sync(p, "", 0, 0, 0, -1, new float[0], 0, new float[0], false);
    }

    public static final class Snapshot implements IMessage {

        String name;
        boolean charged;
        double x, y, z;
        int age, points, souls, target, owner, slot, received, origin, sequence;
        float[] swords, drives = new float[0];
        // Client-only outgoing dual pose; do not serialize or retain a snapshot chain.
        String priorDual;
        float priorAge;

        void transitionFrom(Snapshot prev) {
            if (prev == null || prev.slot != slot || DualBlades.stage(name) < 0) return;
            if (name.equals(prev.name) && origin == prev.origin) {
                priorDual = prev.priorDual;
                priorAge = prev.priorAge;
            } else if (DualBlades.stage(prev.name) >= 0 && origin >= prev.origin) {
                priorDual = prev.name;
                priorAge = origin - prev.origin;
            }
        }

        // Client-only previous positions. Never retain snapshot chains.
        float[] priorSwords;
        int[] priorIndices;
        float[] priorDrives;
        int projectileTick;
        double priorX, priorY, priorZ;

        @Override
        public void toBytes(ByteBuf b) {
            ByteBufUtils.writeUTF8String(b, name);
            b.writeBoolean(charged)
                .writeDouble(x)
                .writeDouble(y)
                .writeDouble(z)
                .writeInt(sequence)
                .writeInt(age)
                .writeInt(points)
                .writeInt(souls)
                .writeInt(target)
                .writeInt(owner)
                .writeByte(slot)
                .writeShort(swords.length);
            for (float value : swords) b.writeFloat(value);
            b.writeShort(drives.length);
            for (float value : drives) b.writeFloat(value);
        }

        @Override
        public void fromBytes(ByteBuf b) {
            name = ByteBufUtils.readUTF8String(b);
            charged = b.readBoolean();
            x = b.readDouble();
            y = b.readDouble();
            z = b.readDouble();
            sequence = b.readInt();
            age = b.readInt();
            points = b.readInt();
            souls = b.readInt();
            target = b.readInt();
            owner = b.readInt();
            slot = b.readUnsignedByte();
            int n = b.readUnsignedShort();
            if (n % PhantomVolley.STRIDE != 0 || n > 584 * PhantomVolley.STRIDE || n * 4 + 2 > b.readableBytes())
                throw new IllegalArgumentException("Sword packet");
            swords = new float[n];
            for (int i = 0; i < n; i++) swords[i] = b.readFloat();
            int count = b.readUnsignedShort();
            if (count % BladeDrives.STRIDE != 0 || count > BladeDrives.MAX * BladeDrives.STRIDE
                || count * 4 != b.readableBytes()) throw new IllegalArgumentException("Drive packet");
            drives = new float[count];
            for (int i = 0; i < count; i++) drives[i] = b.readFloat();
        }
    }

    public static final class Display implements IMessageHandler<Snapshot, IMessage> {

        @Override
        public IMessage onMessage(Snapshot m, MessageContext ctx) {
            net.minecraft.client.Minecraft.getMinecraft()
                .func_152344_a(() -> { BladeInput.receive(m); });
            return null;
        }
    }
}
