package com.gtnhthing.storage;

import net.minecraft.nbt.NBTBase;
import net.minecraft.nbt.NBTTagByteArray;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagIntArray;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.nbt.NBTTagString;

final class StoreSnbt {

    private final String source;
    private int pos;

    private StoreSnbt(String text) {
        source = text;
    }

    static NBTTagCompound read(String text) {
        if (text.length() > 24576) throw new IllegalArgumentException();
        StoreSnbt parser = new StoreSnbt(text.trim());
        NBTBase value = parser.value(0);
        if (parser.pos != parser.source.length() || !(value instanceof NBTTagCompound result))
            throw new IllegalArgumentException();
        return result;
    }

    private boolean eat(char c) {
        if (pos >= source.length() || source.charAt(pos) != c) return false;
        pos++;
        return true;
    }

    private void require(char c) {
        if (!eat(c)) throw new IllegalArgumentException();
    }

    private String string() {
        require('"');
        StringBuilder out = new StringBuilder();
        while (!eat('"')) {
            eat('\\');
            out.append(source.charAt(pos++));
        }
        return out.toString();
    }

    private NBTBase value(int depth) {
        if (depth > 32) throw new IllegalArgumentException();
        if (eat('{')) {
            NBTTagCompound tag = new NBTTagCompound();
            if (!eat('}')) {
                do {
                    String key = string();
                    require(':');
                    tag.setTag(key, value(depth + 1));
                } while (eat(','));
                require('}');
            }
            return tag;
        }
        if (eat('[')) {
            boolean bytes = eat('B'), ints = !bytes && eat('I');
            if (bytes || ints) require(';');
            NBTTagList list = new NBTTagList();
            int type = 0;
            if (!eat(']')) {
                do {
                    NBTBase next = value(depth + 1);
                    if (type != 0 && next.getId() != type) throw new IllegalArgumentException();
                    type = next.getId();
                    list.appendTag(next);
                } while (eat(','));
                require(']');
            }
            if (bytes) {
                byte[] arr = new byte[list.tagCount()];
                for (int i = arr.length - 1; i >= 0; i--)
                    arr[i] = ((net.minecraft.nbt.NBTTagByte) list.removeTag(i)).func_150290_f();
                return new NBTTagByteArray(arr);
            }
            if (ints) {
                int[] arr = new int[list.tagCount()];
                for (int i = arr.length - 1; i >= 0; i--)
                    arr[i] = ((net.minecraft.nbt.NBTTagInt) list.removeTag(i)).func_150287_d();
                return new NBTTagIntArray(arr);
            }
            return list;
        }
        if (source.charAt(pos) == '"') return new NBTTagString(string());
        int start = pos;
        while (pos < source.length() && ",]}".indexOf(source.charAt(pos)) < 0) pos++;
        String token = source.substring(start, pos), num = token.substring(0, token.length() - 1);
        switch (Character.toLowerCase(token.charAt(token.length() - 1))) {
            case 'b':
                return new net.minecraft.nbt.NBTTagByte(Byte.parseByte(num));
            case 's':
                return new net.minecraft.nbt.NBTTagShort(Short.parseShort(num));
            case 'l':
                return new net.minecraft.nbt.NBTTagLong(Long.parseLong(num));
            case 'f':
                return new net.minecraft.nbt.NBTTagFloat(Float.parseFloat(num));
            case 'd':
                return new net.minecraft.nbt.NBTTagDouble(Double.parseDouble(num));
            default:
                return new net.minecraft.nbt.NBTTagInt(Integer.parseInt(token));
        }
    }

    private static String quote(String s) {
        return "\"" + s.replace("\\", "\\\\")
            .replace("\"", "\\\"") + "\"";
    }

    static String encode(NBTBase value) {
        StringBuilder out = new StringBuilder();
        if (value instanceof NBTTagCompound tag) {
            out.append('{');
            for (String k : new java.util.TreeSet<String>(tag.func_150296_c())) {
                if (out.length() > 1) out.append(',');
                out.append(quote(k))
                    .append(':')
                    .append(encode(tag.getTag(k)));
            }
            return out.append('}')
                .toString();
        }
        if (value instanceof NBTTagList entries) {
            NBTTagList copy = (NBTTagList) entries.copy();
            String[] parts = new String[copy.tagCount()];
            for (int i = parts.length - 1; i >= 0; i--) parts[i] = encode(copy.removeTag(i));
            return "[" + String.join(",", parts) + "]";
        }
        if (value instanceof NBTTagString text) return quote(text.func_150285_a_());
        if (value instanceof NBTTagByteArray bytes) {
            out.append("[B;");
            for (byte b : bytes.func_150292_c()) {
                if (out.length() > 3) out.append(',');
                out.append(b)
                    .append('b');
            }
            return out.append(']')
                .toString();
        }
        if (value instanceof NBTTagIntArray ints) {
            out.append("[I;");
            for (int i : ints.func_150302_c()) {
                if (out.length() > 3) out.append(',');
                out.append(i);
            }
            return out.append(']')
                .toString();
        }
        return value.toString();
    }
}
