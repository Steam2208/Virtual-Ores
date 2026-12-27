package local.virtualores.client;

import com.mojang.blaze3d.platform.NativeImage;
import local.virtualores.OreKind;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;

/** Material identity, not categorical list position. Only reads client-owned atlas pixels. */
final class OrePreviewColors {
    private OrePreviewColors() {}

    static int resolve(OreKind ore) {
        for(OreKind vanilla:OreKind.defaults())
            if(ore.blockId.equals(vanilla.blockId) || ore.blockId.equals(vanilla.deepBlockId))
                return 0xff000000 | vanilla.color;
        if(ore.blockId.equals("minecraft:nether_gold_ore"))return 0xff000000 | OreKind.GOLD.color;
        if(ore.blockId.equals("minecraft:nether_quartz_ore"))return 0xffe5d9c5;
        if(ore.blockId.equals("minecraft:ancient_debris"))return 0xffaa8176;
        var block=BuiltInRegistries.BLOCK.get(ResourceLocation.parse(ore.blockId));
        var sprite=Minecraft.getInstance().getBlockRenderer().getBlockModel(block.defaultBlockState()).getParticleIcon();
        if(sprite.contents().name().equals(net.minecraft.client.renderer.texture.MissingTextureAtlasSprite.getLocation()))
            return 0xff000000 | ore.color;
        // Do not close this image: its lifetime belongs to the texture atlas.
        return extract(sprite.contents().getOriginalImage());
    }

    /** Dominant chromatic cluster excludes neutral host rock; neutral ores keep a neutral color. */
    static int extract(NativeImage image) {
        long[] weights=new long[4096],red=new long[4096],green=new long[4096],blue=new long[4096];
        int stride=Math.max(1,(int)Math.ceil(Math.sqrt((double)image.getWidth()*image.getHeight()/65536.0)));
        for(int y=0;y<image.getHeight();y+=stride)for(int x=0;x<image.getWidth();x+=stride) {
            int pixel=image.getPixelRGBA(x,y),alpha=pixel>>>24;
            if(alpha<128)continue;
            int r=pixel&255,g=(pixel>>>8)&255,b=(pixel>>>16)&255;
            int max=Math.max(r,Math.max(g,b)),min=Math.min(r,Math.min(g,b));
            // Saturated mineral flecks outweigh grey stone without inventing a new hue.
            long weight=(max-min>=24 && (max-min)*5>=max)?16:1;
            int bucket=((r>>>4)<<8)|((g>>>4)<<4)|(b>>>4);
            weights[bucket]+=weight;red[bucket]+=(long)r*weight;green[bucket]+=(long)g*weight;blue[bucket]+=(long)b*weight;
        }
        int best=0;
        for(int i=1;i<weights.length;i++)if(weights[i]>weights[best])best=i;
        if(weights[best]==0)return 0xffb3c2cd;
        int r=(int)(red[best]/weights[best]),g=(int)(green[best]/weights[best]),b=(int)(blue[best]/weights[best]);
        return 0xff000000|(r<<16)|(g<<8)|b;
    }
}
