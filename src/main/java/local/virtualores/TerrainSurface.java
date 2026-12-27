package local.virtualores;

import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;

/** Natural generator terrain only: never loads chunks or reads mutable player-built blocks. */
public final class TerrainSurface {
    private TerrainSurface() {}
    /** Skip a solid roof, then air/fluid; lava can touch the roof without an air gap. */
    public static int caveFloor(net.minecraft.world.level.NoiseColumn column,int bottom,int top) {
        int y=top;
        while(y>=bottom && !column.getBlock(y).isAir() && column.getBlock(y).getFluidState().isEmpty())y--;
        while(y>=bottom && (column.getBlock(y).isAir() || !column.getBlock(y).getFluidState().isEmpty()))y--;
        return y;
    }
    public static DepthHeight create(ChunkGenerator generator, RandomState random,
                                     LevelHeightAccessor height, boolean ceiling) {
        // Bounded, shared by all rules in this dimension. Preview and server use this same adapter.
        Map<Long,Integer> cache=new LinkedHashMap<>(16384,.75f,true) {
            @Override protected boolean removeEldestEntry(Map.Entry<Long,Integer> e) { return size()>16384; }
        };
        int bottom=height.getMinBuildHeight(), top=height.getMaxBuildHeight()-1;
        return new DepthHeight(bottom,top,(x,z) -> {
            long key=BlockPos.asLong(x,0,z);
            synchronized(cache) {
                Integer known=cache.get(key);
                if(known!=null)return known;
            }
            int surface;
            if(!ceiling) surface=generator.getBaseHeight(x,z,Heightmap.Types.OCEAN_FLOOR_WG,height,random)-1;
            else {
                // In roofed dimensions use the highest cave floor, not the solid roof.
                var column=generator.getBaseColumn(x,z,height,random);
                surface=caveFloor(column,bottom,Math.min(top,generator.getMinY()+generator.getGenDepth()-1));
            }
            surface=Math.min(top,Math.max(bottom-1,surface));
            synchronized(cache) { cache.put(key,surface); }
            return surface;
        });
    }
}
