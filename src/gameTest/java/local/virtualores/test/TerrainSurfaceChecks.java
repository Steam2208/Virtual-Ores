package local.virtualores.test;

import local.virtualores.TerrainSurface;
import local.virtualores.VirtualOres;

import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** Development-only fixtures for the roof/air/lava boundary, independent of a random world seed. */
public final class TerrainSurfaceChecks {
    private TerrainSurfaceChecks() {}
    public static void run() {
        var solid=Blocks.NETHERRACK.defaultBlockState();
        var air=Blocks.AIR.defaultBlockState();
        var lava=Blocks.LAVA.defaultBlockState();
        check(new BlockState[]{solid,solid,lava,lava,solid,solid},1,"lava directly under roof");
        check(new BlockState[]{solid,solid,lava,air,solid,solid},1,"air and lava under roof");
        check(new BlockState[]{solid,solid,air,air,solid,solid},1,"air under roof");
        check(new BlockState[]{solid,solid,solid,solid},-1,"solid column without a cavity");
        check(new BlockState[]{air,lava,air,air},-1,"void without a solid floor");
        check(new BlockState[]{solid,lava,lava,air},0,"open lava lake");
        int y=TerrainSurface.caveFloor(new NoiseColumn(-64,new BlockState[]{solid,lava,solid}),-64,-62);
        if(y!=-64)throw new AssertionError("Roof floor ignored negative bottom: "+y);
        VirtualOres.LOG.info("GAME TEST PASS: deterministic roof floor fixtures: lava without air, mixed air/lava, solid, void, open lake, negative bottom");
    }
    private static void check(BlockState[] blocks,int expected,String name) {
        int actual=TerrainSurface.caveFloor(new NoiseColumn(0,blocks),0,blocks.length-1);
        if(actual!=expected)throw new AssertionError("Roof floor "+name+": expected "+expected+", got "+actual);
    }
}
