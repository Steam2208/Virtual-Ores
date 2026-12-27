package local.virtualores.client;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import local.virtualores.Geology;
import local.virtualores.OreKind;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/** Seed-derived potential block sites per material, before terrain/host/priority resolution. */
final class GeologyPreview {
    // Numbers and optional shapes disambiguate ores with similar material colors.
    private final Map<String,Integer> materialColors=new HashMap<>();
    private int[] heights={-64,0,64,128,192,256,319};
    private int minY=-64,maxY=319,sampleSpan=96,algorithm=Geology.VERSION;
    private String dimension="minecraft:overworld";
    private static final int[] MASKS={0b000011011,0b010111010,0b101010101,0b111101111,
            0b010101010,0b111010010,0b100010001,0b001010100,
            0b000111000,0b010010010,0b110100110,0b011001011,
            0b101101111,0b100100111,0b110011001,0b000010000};
    private static final int SURFACE=0xff1c2933, INK=0xffe8eff4, MUTED=0xffb3c2cd;
    double yaw=-.65,pitch=.30,zoom=1,panX,panY;
    boolean shapes;
    private String isolatedKey;
    private final Set<String> hidden=new HashSet<>();
    private final Map<String,Integer> slots=new HashMap<>();
    private List<OreKind> cachedRules=List.of();
    private long cachedSeed;
    private local.virtualores.DepthHeight depth;
    private List<Geology.Sample> points=List.of(),shown;
    private Map<String,Integer> pointCounts=Map.of();
    private record Projected(Geology.Sample point,int x,int y,double depth) {}
    private record View(int x,int y,int w,int h,double yaw,double pitch,double zoom,double panX,double panY,boolean shapes,String focus) {}
    private String focus;
    private record Transform(double cy,double sy,double cp,double sp,double scale,int centerX,int centerY,double panX,double panY,double middleY,double height,double span) {
        Projected project(Geology.Sample point,double px,double py,double pz) {
            double dx=(px-span/2)/span,dy=(py-middleY)/height,dz=(pz-span/2)/span;
            double a=dx*cy-dz*sy,b=dx*sy+dz*cy;
            return new Projected(point,centerX+(int)Math.round(a*scale+panX),
                    centerY+(int)Math.round(-(dy*cp-b*sp)*scale+panY),dy*sp+b*cp);
        }
    }
    private View cachedView;
    private PreviewMesh mesh;
    private List<Projected> projected=List.of();
    private final Projected[] labels=new Projected[7];
    private boolean hoverValid;
    private int hoverX,hoverY;
    private Projected hovered;
    private List<Component> hoverText=List.of();
    // Development smoke tests assert reuse/invalidation, rather than fragile FPS thresholds.
    private long projectionBuilds,meshUploads;

    int slot(OreKind ore) { return slots.computeIfAbsent(ore.key(),k -> slots.size()); }
    // Slot numbers survive filtering; material colors also agree across dimensions.
    int color(OreKind ore) { return materialColors.computeIfAbsent(ore.blockId,k -> OrePreviewColors.resolve(ore)); }
    private int pattern(OreKind ore) { return (slot(ore)/8)%MASKS.length; }
    private boolean hypothetical(OreKind ore) {
        return cachedRules.stream().anyMatch(r -> r.key().equals(ore.key()) && !r.enabled);
    }
    String key(OreKind ore) { return Integer.toString(slot(ore)+1); }
    boolean visible(OreKind ore) { return !hidden.contains(ore.key()); }
    private void invalidateVisibility() { shown=null;cachedView=null; }
    /** Transient inspection overrides visibility, without touching saved filters or generation. */
    void isolate(String key) {
        if(java.util.Objects.equals(isolatedKey,key))return;
        isolatedKey=key;invalidateVisibility();
    }
    void toggle(OreKind ore) { if(!hidden.remove(ore.key()))hidden.add(ore.key());invalidateVisibility(); }
    void showAll() { if(!hidden.isEmpty()){hidden.clear();invalidateVisibility();} }
    void showAll(List<OreKind> rules) { for(OreKind ore:rules)hidden.remove(ore.key());invalidateVisibility(); }
    void hideAll(List<OreKind> rules) { for(OreKind ore:rules)hidden.add(ore.key());invalidateVisibility(); }
    void drag(double dx,double dy) {
        yaw-=dx*.012;
        pitch=Math.max(-1.2,Math.min(1.2,pitch+dy*.012));
    }
    void pan(double dx,double dy) { panX+=dx;panY+=dy; }
    void resetView() { yaw=-.65;pitch=.30;zoom=1;panX=0;panY=0; }
    void rebuild(long seed,List<OreKind> rules) {
        rebuild(seed,rules,Geology.VERSION,"minecraft:overworld",-64,319);
    }
    void rebuild(long seed,List<OreKind> rules,int version,String dimension,int lo,int hi) {
        rebuild(seed,rules,version,dimension,lo,hi,null);
    }
    void rebuild(long seed,List<OreKind> rules,int version,String dimension,int lo,int hi,local.virtualores.DepthHeight depth) {
        for(OreKind ore:rules)slot(ore);
        if(seed==cachedSeed && cachedRules.equals(rules) && algorithm==version
                && this.dimension.equals(dimension) && minY==lo && maxY==hi && this.depth==depth)return;
        cachedSeed=seed;cachedRules=List.copyOf(rules);algorithm=version;
        this.dimension=dimension;minY=lo;maxY=hi;this.depth=depth;
        int height=hi-lo+1;
        sampleSpan=Math.min(96,(int)Math.floor(Math.sqrt(4_000_000.0/height)));
        heights=lo==-64 && hi==319?new int[]{-64,0,64,128,192,256,319}:
                java.util.stream.IntStream.range(0,7).map(i -> lo+(int)((long)(hi-lo)*i/6)).toArray();
        // Each material is a separate potential layer: resolving priority without terrain would
        // wrongly let deepslate-only rules consume stone-host sites (and starve later candidates).
        // Temporary active copies never change the draft or saved generation flags.
        List<OreKind> trial=new ArrayList<>();
        for(OreKind r:rules)if(!r.dimensionId.equals(OreKind.UNASSIGNED))
            trial.add(r.enabled?r:r.configured(true,r.minY,r.maxY,r.chance,r.minRadius,r.maxRadius,r.hostId));
        points=new Geology(seed,trial,version,depth).sampleLayers(0,lo,0,sampleSpan-1,hi,sampleSpan-1,1600);
        pointCounts=new HashMap<>();
        for(var p:points)pointCounts.merge(p.ore().key(),1,Integer::sum);
        invalidateVisibility();
    }
    private Transform transform(int x,int y,int w,int h) {
        double cy=Math.cos(yaw),sy=Math.sin(yaw),cp=Math.cos(pitch),sp=Math.sin(pitch);
        double span=Math.abs(cy)+Math.abs(sy),vertical=Math.abs(cp)+span*Math.abs(sp);
        double scale=Math.min(Math.max(20,w-64)/span,Math.max(20,h-52)/vertical)*zoom;
        return new Transform(cy,sy,cp,sp,scale,x+w/2,y+h/2,panX,panY,minY+(maxY-minY+1)/2.0,maxY-minY+1,sampleSpan);
    }
    private List<Geology.Sample> visiblePoints() {
        if(shown==null)shown=points.stream().filter(p -> isolatedKey==null?visible(p.ore()):isolatedKey.equals(p.ore().key())).toList();
        return shown;
    }
    private void prepare(int x,int y,int w,int h) {
        View view=new View(x,y,w,h,yaw,pitch,zoom,panX,panY,shapes,focus);
        if(view.equals(cachedView) && mesh!=null)return;
        Transform t=transform(x,y,w,h);
        List<Projected> next=new ArrayList<>(visiblePoints().size());
        for(Geology.Sample p:visiblePoints()) {
            Projected q=t.project(p,p.x()+.5,p.y()+.5,p.z()+.5);
            // Keep the full data; omit only offscreen marker geometry and hit tests.
            if(q.x>=x-6 && q.x<x+w+6 && q.y>=y-6 && q.y<y+h+6)next.add(q);
        }
        // Potential layers can coincide; the selected material must remain inspectable.
        next.sort(Comparator.comparing((Projected p) -> p.point.ore().key().equals(focus))
                .thenComparingDouble(Projected::depth));
        if(mesh==null)mesh=new PreviewMesh();
        try(PreviewMesh.Builder batch=new PreviewMesh.Builder()) {
            for(int i=0;i<heights.length;i++) {
                int height=heights[i];
                Projected a=t.project(null,0,height,0),b=t.project(null,sampleSpan,height,0);
                Projected c=t.project(null,sampleSpan,height,sampleSpan),d=t.project(null,0,height,sampleSpan);
                line(batch,a,b,0xff34434f);line(batch,b,c,0xff34434f);
                line(batch,c,d,0xff34434f);line(batch,d,a,0xff34434f);
                labels[i]=d;
            }
            if(depth!=null && cachedRules.stream().anyMatch(o -> o.surfaceRelative)) {
                // Natural surface wireframe; no new categorical color and no invented flat sea-level plane.
                for(int xx=0;xx<sampleSpan;xx+=8)for(int zz=0;zz<sampleSpan;zz+=8) {
                    int x2=Math.min(sampleSpan-1,xx+8),z2=Math.min(sampleSpan-1,zz+8);
                    int y0=depth.surfaceY(xx,zz),yx=depth.surfaceY(x2,zz),yz=depth.surfaceY(xx,z2);
                    if(y0<minY)continue;
                    Projected a=t.project(null,xx,y0,zz);
                    if(yx>=minY)line(batch,a,t.project(null,x2,yx,zz),0xff536674);
                    if(yz>=minY)line(batch,a,t.project(null,xx,yz,z2),0xff536674);
                }
            }
            for(int i=0;i<4;i++) {
                int cx=i==1 || i==2?sampleSpan:0,cz=i>=2?sampleSpan:0;
                line(batch,t.project(null,cx,minY,cz),t.project(null,cx,maxY,cz),0xff536674);
            }
            Rect rectangles=batch::rect;
            for(Projected p:next)mark(rectangles,p.x,p.y,p.point.ore());
            batch.upload(mesh);
        }
        projected=next;cachedView=view;hoverValid=false;projectionBuilds++;meshUploads++;
    }
    private static void line(PreviewMesh.Builder batch,Projected a,Projected b,int color) {
        batch.line(a.x,a.y,b.x,b.y,color);
    }
    private void updateHover(int x,int y,int w,int h,int mx,int my) {
        if(hoverValid && mx==hoverX && my==hoverY)return;
        Projected next=null;
        if(mx>=x && my>=y && mx<x+w && my<y+h) {
            int best=36;
            for(Projected p:projected) {
                double dx=p.x-(double)mx,dy=p.y-(double)my,distance=dx*dx+dy*dy;
                if(distance<=best){best=(int)distance;next=p;}
            }
        }
        if(next!=hovered) {
            hovered=next;
            if(next==null)hoverText=List.of();
            else {
                Geology.Sample p=next.point;
                hoverText=List.of(Component.literal(key(p.ore())+" · "+p.ore().label+(hypothetical(p.ore())?" * проба, генерация выключена":"")),
                        Component.literal(p.ore().blockId),Component.literal("X "+p.x()+"  Y "+p.y()+"  Z "+p.z()),
                        Component.literal(p.ore().surfaceRelative && depth!=null
                                ? String.format(java.util.Locale.ROOT,"Глубина %.1f%% · поверхность Y %d",local.virtualores.DepthHeight.percent(
                                        p.y(),Math.max(depth.minY()+1,depth.surfaceY(p.x(),p.z())),depth.minY()),depth.surfaceY(p.x(),p.z()))
                                : "Абсолютный Y"),
                        Component.literal("Потенциальный слой: без породы и приоритета"));
            }
        }
        hoverX=mx;hoverY=my;hoverValid=true;
    }
    void render(GuiGraphics g,Font font,int x,int y,int w,int h,OreKind selected,int mx,int my) {
        g.fill(x,y,x+w,y+h,SURFACE);
        var visible=visiblePoints();
        focus=selected==null?null:selected.key();
        prepare(x,y,w,h);
        updateHover(x,y,w,h,mx,my);
        g.enableScissor(x,y,x+w,y+h);
        mesh.draw(g);
        if(hovered!=null) {
            int hx=hovered.x,hy=hovered.y;
            g.fill(hx-4,hy-4,hx+4,hy-3,INK);g.fill(hx-4,hy+3,hx+4,hy+4,INK);
            g.fill(hx-4,hy-4,hx-3,hy+4,INK);g.fill(hx+3,hy-4,hx+4,hy+4,INK);
        }
        for(int i=0;i<heights.length;i++) {
            Projected d=labels[i];int lx=Math.max(x+3,d.x-42),ly=d.y-4;
            g.fill(lx-1,ly-1,lx+40,ly+9,SURFACE);
            g.drawString(font,"Y "+heights[i],lx,ly,MUTED,false);
        }
        g.disableScissor();
        g.fill(x,y,x+w,y+21,SURFACE);g.fill(x,y+h-18,x+w,y+h,SURFACE);
        g.drawString(font,font.plainSubstrByWidth("X / Z: 0…"+(sampleSpan-1)+"; Y: "+minY+"…"+maxY+(selected!=null && selected.surfaceRelative?" · глубина "+String.format(java.util.Locale.ROOT,"%.1f–%.1f%%",selected.minDepth,selected.maxDepth):""),w-16),x+8,y+7,INK,false);
        String count=isolatedKey==null?"Точек: "+visible.size()+(selected==null?"":" · выбрано: "+
                (visible(selected)?pointCounts.getOrDefault(selected.key(),0):"скрыто"))+" · * проба":
                "Только "+(selected==null?"слой":selected.label)+" · "+visible.size()+" точек";
        g.drawString(font,font.plainSubstrByWidth(count,w-16),x+8,y+h-14,INK,false);
        if(hovered!=null)g.renderTooltip(font,hoverText,java.util.Optional.empty(),mx,my);
    }
    @FunctionalInterface private interface Rect { void fill(int x1,int y1,int x2,int y2,int color); }
    void mark(GuiGraphics g,int x,int y,OreKind ore) { mark(g::fill,x,y,ore); }
    private void mark(Rect target,int x,int y,OreKind ore) {
        int color=color(ore);
        if(!shapes) {
            target.fill(x,y,x+1,y+1,color);
            return;
        }
        int pattern=shapes?(pattern(ore)+slot(ore)%8)%16:pattern(ore);
        for(int dy=0;dy<3;dy++)for(int dx=0;dx<3;dx++)
            if((MASKS[pattern]&(1<<(dy*3+dx)))!=0)target.fill(x+dx-1,y+dy-1,x+dx,y+dy,color);
    }
    private int[] xy(double x,double y,double z,int px,int py,int w,int h) {
        Projected p=transform(px,py,w,h).project(null,x,y,z);return new int[]{p.x,p.y};
    }
    /** Screens can return from sub-editors; retain data/camera, recreate GPU resources lazily. */
    void release() {
        if(mesh!=null){mesh.close();mesh=null;}
        cachedView=null;hoverValid=false;
    }
}
