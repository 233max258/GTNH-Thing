package com.gtnhthing.pigmee.storage;

import java.util.ArrayList;
import java.util.List;

import appeng.api.networking.security.BaseActionSource;
import appeng.api.storage.IMEInventoryHandler;
import appeng.api.storage.IMEMonitorHandlerReceiver;
import appeng.api.storage.MEMonitorHandler;
import appeng.api.storage.data.IAEStack;
import appeng.api.storage.data.IItemList;
import appeng.util.IterationCounter;

/**
 * 合成站用的 ME 列表监视器。
 *
 * <p>
 * 底层只是相邻容器的 {@link IMEInventoryHandler}；AE2 的终端容器通过 {@code IMEMonitor} 的监听者
 * 收到变化通知。相邻箱子没有 AE2 的网格通知，所以这里每 10 tick 采一次快照比较，把差异推给监听者。
 */
public class StationMonitor<T extends IAEStack<T>> extends MEMonitorHandler<T> {

    private int listeners;
    private IItemList<T> lastSnapshot;

    public StationMonitor(final IMEInventoryHandler<T> handler) {
        super(handler);
    }

    @Override
    @SuppressWarnings("rawtypes")
    public void addListener(final IMEMonitorHandlerReceiver l, final Object verificationToken) {
        super.addListener(l, verificationToken);
        this.listeners++;
        this.lastSnapshot = null;
    }

    @Override
    @SuppressWarnings("rawtypes")
    public void removeListener(final IMEMonitorHandlerReceiver l) {
        super.removeListener(l);
        if (this.listeners > 0) {
            this.listeners--;
        }
        if (this.listeners == 0) {
            this.lastSnapshot = null;
        }
    }

    public boolean hasListeners() {
        return this.listeners > 0;
    }

    /**
     * 比较相邻容器当前内容与上次快照，把增减量广播给监听者。监听者（AE2 的
     * {@code ContainerMEMonitorable}）收到后会把绝对值写回客户端列表。
     */
    public void pollChanges() {
        if (this.listeners <= 0) {
            return;
        }
        final IItemList<T> now = (IItemList<T>) getStackType().createList();
        getHandler().getAvailableItems(now, IterationCounter.fetchNewId());
        if (this.lastSnapshot == null) {
            this.lastSnapshot = now;
            return;
        }
        final List<IAEStack<?>> diffs = new ArrayList<IAEStack<?>>();
        for (final T stack : now) {
            final T old = this.lastSnapshot.findPrecise(stack);
            final long oldSize = old == null ? 0 : old.getStackSize();
            final long diff = stack.getStackSize() - oldSize;
            if (diff != 0) {
                final T copy = stack.copy();
                copy.setStackSize(diff);
                diffs.add(copy);
            }
        }
        for (final T stack : this.lastSnapshot) {
            if (now.findPrecise(stack) == null) {
                final T copy = stack.copy();
                copy.setStackSize(-stack.getStackSize());
                diffs.add(copy);
            }
        }
        this.lastSnapshot = now;
        if (!diffs.isEmpty()) {
            notifyListenersOfChange(diffs, new BaseActionSource());
        }
    }
}
