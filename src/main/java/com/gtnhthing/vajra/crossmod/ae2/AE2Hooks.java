package com.gtnhthing.vajra.crossmod.ae2;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.tileentity.TileEntity;
import net.minecraftforge.common.util.ForgeDirection;

import appeng.api.parts.IPartHost;
import appeng.api.util.IOrientable;

/** 扳手（AE2 方块旋转），照抄 GTNH 的 BehaviourWrench 里的 AE2 分支。 */
public final class AE2Hooks {

    private AE2Hooks() {}

    public static boolean isAvailable() {
        return cpw.mods.fml.common.Loader.isModLoaded("appliedenergistics2");
    }

    public static boolean isAEPart(TileEntity tile) {
        return tile instanceof IPartHost;
    }

    /**
     * GTNH 扳手行为里的 AE2 部分：默认改「上方向」，潜行改「前方向」。
     *
     * @return 是否旋转成功（调用方负责扣电）
     */
    @SuppressWarnings("Duplicates")
    public static boolean rotateOrientable(EntityPlayer player, TileEntity tile, ForgeDirection direction) {
        if (!(tile instanceof IOrientable orientable)) return false;
        if (!orientable.canBeRotated()) return false;

        ForgeDirection front = orientable.getForward();
        ForgeDirection up = orientable.getUp();

        // ME 接口这类初始朝向是 UNKNOWN 的方块要先兜底
        if (front == ForgeDirection.UNKNOWN) {
            front = (direction == ForgeDirection.UP || direction == ForgeDirection.DOWN) ? ForgeDirection.NORTH
                : ForgeDirection.UP;
        }

        ForgeDirection back = front.getOpposite();
        ForgeDirection down = up.getOpposite();

        if (direction == up || direction == front) {
            if (!player.isSneaking() && direction == up) {
                orientable.setOrientation(front.getRotation(up), up);
                return true;
            }
            if (player.isSneaking() && direction == front) {
                orientable.setOrientation(
                    front,
                    up.getRotation(front)
                        .getRotation(front));
                return true;
            }
        }

        if (player.isSneaking()) {
            if (direction == up || direction == down) {
                orientable.setOrientation(direction, down.getRotation(front.getRotation(direction)));
            } else {
                orientable.setOrientation(direction, up);
            }
        } else {
            if (direction == front || direction == back) {
                orientable.setOrientation(back.getRotation(up.getRotation(direction)), direction);
            } else {
                orientable.setOrientation(front, direction);
            }
        }
        return true;
    }
}
