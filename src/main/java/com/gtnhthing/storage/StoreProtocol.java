package com.gtnhthing.storage;

import io.netty.buffer.ByteBuf;

final class StoreProtocol {

    static final int SINGLE_LIMIT = 132;
    static final int DOUBLE_LIMIT = 2 * SINGLE_LIMIT;
    private static final int EXTENDED = 255;

    private StoreProtocol() {}

    static int highBase(int cells) {
        return cells <= SINGLE_LIMIT ? 200 : 600;
    }

    static int rows(int cells, int columns) {
        return (cells + columns - 1) / columns;
    }

    static void writeIndex(ByteBuf buf, int value) {
        if (value < 0 || value > DOUBLE_LIMIT)
            throw new IllegalArgumentException("Storage index out of range: " + value);
        if (value < EXTENDED) buf.writeByte(value);
        else buf.writeByte(EXTENDED)
            .writeShort(value);
    }

    static int readIndex(ByteBuf buf) {
        if (!buf.isReadable()) return -1;
        int value = buf.readUnsignedByte();
        if (value != EXTENDED) return value;
        if (buf.readableBytes() < 2) return -1;
        value = buf.readUnsignedShort();
        return value >= EXTENDED && value <= DOUBLE_LIMIT ? value : -1;
    }
}
