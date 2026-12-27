package local.virtualores;

import java.util.function.IntBinaryOperator;

/** Immutable coordinate system. The supplied natural surface must not depend on player edits. */
public record DepthHeight(int minY, int maxY, IntBinaryOperator surface) {
    public DepthHeight {
        if (minY > maxY || surface == null) throw new IllegalArgumentException("Invalid depth context");
    }
    public int surfaceY(int x, int z) { return Math.min(maxY, surface.applyAsInt(x,z)); }
    public int atDepth(int x, int z, double percent) {
        return atDepth(surfaceY(x,z),percent);
    }
    public int atDepth(int top, double percent) {
        return (int)Math.round(top-(top-(double)minY)*percent/100.0);
    }
    public boolean contains(OreKind ore,int x,int y,int z) {
        if (y<minY || y>maxY) return false;
        int top=surfaceY(x,z);
        return top>=minY && y>=atDepth(top,ore.maxDepth) && y<=atDepth(top,ore.minDepth);
    }
    public static double percent(int y,int surface,int bottom) {
        if(surface<=bottom)throw new IllegalArgumentException("Surface must be above bottom");
        return Math.max(0,Math.min(100,100.0*(surface-(double)y)/(surface-(double)bottom)));
    }
}
