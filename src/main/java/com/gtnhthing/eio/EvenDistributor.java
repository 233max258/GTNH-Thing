package com.gtnhthing.eio;

/** Water filling with integer shares. Indices refer to the stable, sorted route list. */
public final class EvenDistributor {

    public interface Sink {

        int offer(int index, int amount);
    }

    private int[] active = new int[8];
    private int size;
    private int next;

    public void clear() {
        size = 0;
    }

    public void add(int index) {
        if (size == active.length) active = java.util.Arrays.copyOf(active, size * 2);
        active[size++] = index;
    }

    public int next() {
        return next;
    }

    public int distribute(int total, int routes, Sink sink) {
        int remaining = total;
        while (remaining > 0 && size > 0) {
            // Only hand out the remainder after all surviving ports received the same base.
            final int base = Math.max(1, remaining / size);
            int survivors = 0;
            for (int i = 0; i < size && remaining > 0; i++) {
                final int index = active[i];
                final int accepted = Math.min(base, Math.max(0, sink.offer(index, base)));
                if (accepted > 0) {
                    remaining -= accepted;
                    next = (index + 1) % routes;
                }
                if (accepted == base) active[survivors++] = index;
            }
            size = survivors;
        }
        return total - remaining;
    }
}
