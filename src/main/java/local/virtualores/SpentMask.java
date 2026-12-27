package local.virtualores;

import java.util.BitSet;

/** Compact per-chunk exhaustion mask; deliberately has no Minecraft dependency for tests. */
public final class SpentMask {
    private final BitSet bits;
    public SpentMask() { bits = new BitSet(); }
    public SpentMask(long[] words) { bits = BitSet.valueOf(words); }
    public long[] words() { return bits.toLongArray(); }
    public static int index(int x, int y, int z, int minY) {
        if (y < minY || y - minY >= 4096) throw new IllegalArgumentException("Y outside mask range");
        return ((y - minY) << 8) | ((z & 15) << 4) | (x & 15);
    }
    public boolean contains(int index) { return bits.get(index); }
    public boolean mark(int index) {
        boolean changed = !bits.get(index);
        bits.set(index);
        return changed;
    }
}
