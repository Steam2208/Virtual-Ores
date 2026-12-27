package local.virtualores.testclient;

import local.virtualores.client.OreSetupScreen;
import local.virtualores.client.CreationSetup;

import java.util.List;
import local.virtualores.VirtualOres;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/** Development-only UI driver. Not included in production JAR and never runs without explicit property. */
@EventBusSubscriber(modid="virtualores_test",value=Dist.CLIENT)
public final class UiSmoke {
    private static int stage,wait,ticks,pixelIndex,pixelReturn,pixelSelection;
    private static Screen pointerScreen;
    private static int pointerFrames,lastFrameX,lastFrameY,pointerTargetX,pointerTargetY;
    private static long pointerDeadline,pointerRetryAt;
    @SubscribeEvent public static void rendered(net.neoforged.neoforge.client.event.ScreenEvent.Render.Post event) {
        if(event.getScreen()==pointerScreen) {
            lastFrameX=event.getMouseX();lastFrameY=event.getMouseY();
            // Count only consecutive frames where the real OS cursor reached its target.
            if(Math.abs(lastFrameX-pointerTargetX)<=1 && Math.abs(lastFrameY-pointerTargetY)<=1)
                pointerFrames++;
            else pointerFrames=0;
        }
    }
    private static Object pixelSamples;
    private static CreateWorldScreen creation;
    private static void click(Screen screen,String prefix) {
        Button button=screen.children().stream().filter(x -> x instanceof Button)
                .map(x -> (Button)x).filter(b -> b.getMessage().getString().startsWith(prefix)).findFirst()
                .orElseThrow(() -> new AssertionError("Missing button "+prefix+" on "+screen.getClass()));
        button.onPress();
    }
    private static Object field(Object target,String name) throws ReflectiveOperationException {
        var field=target.getClass().getDeclaredField(name);field.setAccessible(true);return field.get(target);
    }
    private static void checkPreview(OreSetupScreen screen) throws ReflectiveOperationException {
        Object preview=field(screen,"preview");
        var points=(List<?>)field(preview,"points");
        long kinds=points.stream().map(p -> ((local.virtualores.Geology.Sample)p).ore().id).distinct().count();
        if(kinds<11)throw new AssertionError("Preview must include 8 defaults and all disabled OW candidates, got "+kinds);
        for(String id:List.of("zinc_ore","deepslate_zinc_ore"))
            if(points.stream().noneMatch(p -> ((local.virtualores.Geology.Sample)p).ore().blockId.equals("virtualores_test:"+id)))
                throw new AssertionError("Potential zinc variant disappeared behind earlier rules: "+id);
        var allRules=(List<?>)field(screen,"rules");var before=List.copyOf(allRules);
        var rules=(List<?>)method(screen,"dimensionRules").invoke(screen);
        var color=preview.getClass().getDeclaredMethod("color",local.virtualores.OreKind.class);color.setAccessible(true);
        java.util.Set<Integer> colors=new java.util.HashSet<>();
        for(int i=0;i<8;i++)colors.add((int)color.invoke(preview,rules.get(i)));
        if(colors.size()!=8)throw new AssertionError("Base ores lost distinct colors");
        if((int)color.invoke(preview,rules.get(rules.size()-1))==0xffb3c2cd)
            throw new AssertionError("Additional ore fell back to gray");
        double yaw=(double)field(preview,"yaw");
        double px=(int)field(screen,"plotX")+(int)field(screen,"plotWidth")/2.0,
                py=(int)field(screen,"plotY")+(int)field(screen,"plotHeight")/2.0;
        screen.mouseClicked(px,py,0);
        screen.mouseDragged(px+30,py,0,30,0);
        screen.mouseReleased(px+30,py,0);
        if((double)field(preview,"yaw")>=yaw)throw new AssertionError("Right drag did not reverse old yaw direction; plot="+
                field(screen,"plotWidth")+"x"+field(screen,"plotHeight")+", yaw="+field(preview,"yaw"));
        checkPan(screen);
        int oldWidth=(int)field(screen,"plotWidth"),oldHeight=(int)field(screen,"plotHeight");
        var samples=field(preview,"points");
        click(screen,"Развернуть");
        if(!(boolean)field(screen,"fullscreen") || (int)field(screen,"plotWidth")<=oldWidth
                || (int)field(screen,"plotHeight")<=oldHeight)throw new AssertionError("Fullscreen did not enlarge plot");
        if(field(preview,"points")!=samples)throw new AssertionError("Fullscreen regenerated samples");
        click(screen,"Скрыть");
        if(((java.util.Set<?>)field(preview,"hidden")).size()!=rules.size()
                || screen.children().stream().filter(x -> x instanceof Button).map(x -> (Button)x)
                    .anyMatch(b -> b.getMessage().getString().startsWith("[x]")))
            throw new AssertionError("Fullscreen hide-all did not refresh legend");
        click(screen,"Все");
        if(!((java.util.Set<?>)field(preview,"hidden")).isEmpty()
                || screen.children().stream().filter(x -> x instanceof Button).map(x -> (Button)x)
                    .anyMatch(b -> b.getMessage().getString().startsWith("[ ]")))
            throw new AssertionError("Fullscreen show-all did not refresh legend");
        checkPan(screen);
        screen.keyPressed(256,0,0);
        if((boolean)field(screen,"fullscreen") || Minecraft.getInstance().screen!=screen)
            throw new AssertionError("Escape discarded setup rather than leaving fullscreen");
        click(screen,"Да");
        if(((java.util.Set<?>)field(preview,"hidden")).size()!=1)throw new AssertionError("Per-ore hide failed");
        click(screen,"Все");
        if(!((java.util.Set<?>)field(preview,"hidden")).isEmpty())throw new AssertionError("Show all failed");
        click(screen,"Скрыть");
        if(((java.util.Set<?>)field(preview,"hidden")).size()!=rules.size())throw new AssertionError("Hide all failed");
        click(screen,"Все");
        if(!before.equals(field(screen,"rules")))throw new AssertionError("Visibility changed generation rules");
        VirtualOres.LOG.info("UI PREVIEW PASS: all 8 ores plus disabled modded candidates including both zinc variants, independent hide/all filters, stable rules, corrected right drag");
    }
    private static void checkDimensions(OreSetupScreen screen) throws ReflectiveOperationException {
        var catalog=(List<local.virtualores.client.OreCatalog.Entry>)field(screen,"catalog");
        if(catalog.size()<=128)throw new AssertionError("Large catalog fixture missing");
        var crystal=catalog.stream().filter(e -> e.id().equals("virtualores_test:zz_matrix")).findFirst().orElseThrow(
                () -> new AssertionError("Untagged non-ore-named OreFeature output was missed"));
        if(!crystal.standard() || !crystal.dimensions().equals(java.util.Set.of("virtualores_test:mines"))
                || !crystal.host("virtualores_test:mines").equals("minecraft:stone"))
            throw new AssertionError("Custom feature dimension/host provenance lost: "+crystal);
        var modifier=catalog.stream().filter(e -> e.id().equals("virtualores_test:aa_modifier")).findFirst().orElseThrow();
        if(!modifier.dimensions().contains("minecraft:overworld"))throw new AssertionError("NeoForge add_features missing before server startup");
        var injected=catalog.stream().filter(e -> e.id().equals("virtualores_test:injected_nether_ore")).findFirst().orElseThrow();
        if(!injected.dimensions().equals(java.util.Set.of("minecraft:the_nether"))
                || !injected.host("minecraft:the_nether").equals("minecraft:netherrack,minecraft:soul_soil"))
            throw new AssertionError("Tagged injected Nether biome not discovered/isolated: "+injected);
        var parent=(CreateWorldScreen)field(screen,"parent");
        var settings=parent.getUiState().getSettings();
        var stems=settings.selectedDimensions().bake(settings.datapackDimensions()).dimensions();
        if(stems.entrySet().stream().flatMap(d -> d.getValue().generator().getBiomeSource().possibleBiomes().stream())
                .anyMatch(b -> b.unwrapKey().map(k -> k.location().toString()).orElse("").equals("virtualores_test:injected_nether")))
            throw new AssertionError("Injected biome fixture must be absent from creation-time sources");
        for(String id:List.of("zinc_ore","deepslate_zinc_ore")) {
            var entry=catalog.stream().filter(e -> e.id().equals("virtualores_test:"+id)).findFirst().orElseThrow();
            String host=id.startsWith("deepslate")?"minecraft:deepslate":"minecraft:stone";
            if(!entry.dimensions().equals(java.util.Set.of("minecraft:overworld")) || !entry.host("minecraft:overworld").equals(host))
                throw new AssertionError("Stone/deepslate target provenance collapsed: "+entry);
        }
        VirtualOres.LOG.info("UI INJECTED NETHER CATALOG PASS: tagged biome absent from possibleBiomes, Nether-only ore found; zinc hosts kept separate");
        if(catalog.stream().anyMatch(e -> e.id().equals("minecraft:dirt") || e.id().equals("minecraft:granite")))
            throw new AssertionError("Decorative vanilla OreFeature targets classified as ores");
        var rules=(List<local.virtualores.OreKind>)field(screen,"rules");
        Object preview=field(screen,"preview");
        var all=List.copyOf(rules);var samples=field(preview,"points");
        int custom=-1,nether=-1,unknown=-1;
        var dims=(List<local.virtualores.client.PreviewDimension>)field(screen,"dimensions");
        for(int i=0;i<dims.size();i++) {
            if(dims.get(i).id().equals("virtualores_test:mines"))custom=i;
            if(dims.get(i).id().equals("minecraft:the_nether"))nether=i;
            if(dims.get(i).id().equals(local.virtualores.OreKind.UNASSIGNED))unknown=i;
        }
        if(custom<0 || nether<0 || unknown<0)throw new AssertionError("Dimension selector incomplete");
        var select=method(screen,"selectDimension",int.class);
        select.invoke(screen,nether);
        if((int)field(preview,"minY")!=0 || (int)field(preview,"maxY")!=255
                || !((List<?>)field(preview,"points")).stream().allMatch(p -> ((local.virtualores.Geology.Sample)p).ore().dimensionId.equals("minecraft:the_nether")))
            throw new AssertionError("Nether includes OW points/wrong height");
        for(String id:List.of("virtualores_test:injected_nether_ore","minecraft:ancient_debris")) {
            int at=java.util.stream.IntStream.range(0,rules.size()).filter(i -> rules.get(i).blockId.equals(id)
                    && rules.get(i).dimensionId.equals("minecraft:the_nether")).findFirst().orElseThrow();
            var auto=rules.get(at);
            String expected=id.equals("minecraft:ancient_debris")
                    ? "#minecraft:base_stone_nether,minecraft:netherrack,minecraft:sculk"
                    : "minecraft:netherrack,minecraft:soul_soil";
            if(!auto.hostId.equals(expected))throw new AssertionError("Multi-target catalog lost hosts: "+auto.hostId);
            // '+' must enable directly, not send the player to an editor for a missing host.
            method(screen,"toggleGeneration",int.class).invoke(screen,at);
            if(Minecraft.getInstance().screen!=screen || !rules.get(at).enabled)
                throw new AssertionError("Multi-host candidate still requires manual host selection: "+id);
            new local.virtualores.OreBlocks.Palette(new local.virtualores.OreProfile(true,List.of(rules.get(at))));
            setField(screen,"selected",at);click(screen,"Параметры…");
            var editor=Minecraft.getInstance().screen;
            if(!((EditBox)field(editor,"host")).getValue().equals(expected))
                throw new AssertionError("Editor lost multi-host value: "+id);
            click(editor,"Выбрать…");
            var choices=(List<?>)field(Minecraft.getInstance().screen,"choices");
            boolean found=false,netherGroup=false;
            for(Object choice:choices) {
                String value=(String)field(choice,"id");
                found|=value.equals(expected);netherGroup|=value.equals("#minecraft:base_stone_nether");
            }
            if(!found || !netherGroup)throw new AssertionError("Picker lost detected host set/Nether group");
            Minecraft.getInstance().screen.onClose();editor.onClose();
            method(screen,"toggleGeneration",int.class).invoke(screen,at);
        }
        VirtualOres.LOG.info("UI MULTI HOST PASS: ruby netherrack/soul soil; debris Nether group plus sculk; quick enable, editor and picker preserve complete target sets");
        select.invoke(screen,custom);
        var customRules=(List<local.virtualores.OreKind>)method(screen,"dimensionRules").invoke(screen);
        if(customRules.size()!=1 || !customRules.getFirst().blockId.equals("virtualores_test:zz_matrix"))
            throw new AssertionError("Custom dimension catalog not isolated");
        int index=rules.indexOf(customRules.getFirst());
        if(rules.get(index).enabled || ((List<?>)field(preview,"points")).isEmpty())
            throw new AssertionError("Disabled modded candidate must have a trial preview before +");
        click(screen,"Да");
        if(!((List<?>)method(preview,"visiblePoints").invoke(preview)).isEmpty() || rules.get(index).enabled)
            throw new AssertionError("Trial visibility changed generation or retained visible points");
        click(screen,"Все");
        if(((List<?>)method(preview,"visiblePoints").invoke(preview)).isEmpty() || rules.get(index).enabled)
            throw new AssertionError("Show-all failed to preview a disabled modded candidate");
        method(screen,"toggleGeneration",int.class).invoke(screen,index);
        if(((List<?>)field(preview,"points")).isEmpty())throw new AssertionError("Quick enable did not sample modded ore");
        int color=(int)method(preview,"color",local.virtualores.OreKind.class).invoke(preview,rules.get(index));
        click(screen,"Развернуть");
        if(!((List<?>)field(preview,"points")).stream().allMatch(p ->
                ((local.virtualores.Geology.Sample)p).ore().dimensionId.equals("virtualores_test:mines")))
            throw new AssertionError("Fullscreen mixes dimensions");
        click(screen,"Назад");
        method(screen,"toggleGeneration",int.class).invoke(screen,index);
        select.invoke(screen,0);
        if(!sites((List<?>)samples).equals(sites((List<?>)field(preview,"points"))))throw new AssertionError("Dimension switch changed OW sites");
        int sameColor=(int)method(preview,"color",local.virtualores.OreKind.class).invoke(preview,rules.get(index));
        if(sameColor!=color)throw new AssertionError("Dimension switch repainted ore");
        select.invoke(screen,unknown);
        if(((List<?>)method(screen,"dimensionRules").invoke(screen)).size()<140)
            throw new AssertionError("Candidates after 128 silently dropped");
        select.invoke(screen,0);
        // Restore exact rule objects so the old navigation/cache checks retain identity assumptions.
        rules.clear();rules.addAll(all);
        ((java.util.Set<String>)field(screen,"retained")).removeAll(List.of("virtualores_test:mines|virtualores_test:zz_matrix",
                "minecraft:the_nether|virtualores_test:injected_nether_ore","minecraft:the_nether|minecraft:ancient_debris"));
        select.invoke(screen,0);
        VirtualOres.LOG.info("UI DIMENSIONS PASS: >128 candidates, untagged modded feature, true dimension/host, no decorative rocks, quick enable, fullscreen isolation, stable colors/sites, Nether heights, unknown group");
    }
    private static final java.util.Map<String,String> expectedDepthSites=new java.util.HashMap<>();
    private static void checkDepthUI(OreSetupScreen screen) throws ReflectiveOperationException {
        var rules=(List<local.virtualores.OreKind>)field(screen,"rules");
        var original=rules.getFirst();
        if(!original.surfaceRelative)throw new AssertionError("New world default still absolute");
        setField(screen,"selected",0);click(screen,"Параметры…");
        Screen editor=Minecraft.getInstance().screen;
        if(!(boolean)field(editor,"relative"))throw new AssertionError("Editor did not select percentage mode");
        if(Double.parseDouble(((EditBox)field(editor,"lo")).getValue())!=original.minDepth
                || Double.parseDouble(((EditBox)field(editor,"hi")).getValue())!=original.maxDepth)
            throw new AssertionError("Opening editor rounded saved fractional depth");
        ((EditBox)field(editor,"lo")).setValue("-1");click(editor,"Применить");
        if(Minecraft.getInstance().screen!=editor || ((String)field(editor,"error")).isEmpty())
            throw new AssertionError("Negative depth accepted");
        ((EditBox)field(editor,"lo")).setValue("30.25");((EditBox)field(editor,"hi")).setValue("85.5");
        click(editor,"Применить");
        if(Minecraft.getInstance().screen!=screen || !rules.getFirst().surfaceRelative
                || rules.getFirst().minDepth!=30.25 || rules.getFirst().maxDepth!=85.5)
            throw new AssertionError("Percentage editor failed to save range");
        click(screen,"Параметры…");editor=Minecraft.getInstance().screen;
        if(!((EditBox)field(editor,"lo")).getValue().equals("30.25"))throw new AssertionError("Depth lost on reopening editor");
        click(editor,"Высота:");
        if((boolean)field(editor,"relative"))throw new AssertionError("Absolute mode switch failed");
        click(editor,"Высота:");
        if(!(boolean)field(editor,"relative"))throw new AssertionError("Percentage mode switch failed");
        editor.onClose();
        method(screen,"updateRule",local.virtualores.OreKind.class,local.virtualores.OreKind.class).invoke(screen,rules.getFirst(),original);
        var widgets=Screen.class.getDeclaredMethod("rebuildWidgets");widgets.setAccessible(true);widgets.invoke(screen);
        var depth=(local.virtualores.DepthHeight)field(field(screen,"preview"),"depth");
        var samples=(List<?>)field(field(screen,"preview"),"points");
        for(Object point:samples) {
            var p=(local.virtualores.Geology.Sample)point;
            if(p.ore().surfaceRelative && !depth.contains(p.ore(),p.x(),p.y(),p.z()))
                throw new AssertionError("Preview point outside local surface-relative band");
        }
        // Save a compact independent layer per default for comparison with the actual created server.
        for(var ore:rules.stream().filter(o->o.enabled && o.dimensionId.equals("minecraft:overworld")).toList()) {
            var own=new local.virtualores.Geology((long)field(screen,"seed"),List.of(ore),2,depth)
                    .sampleLayers(0,-64,0,31,127,31,80);
            expectedDepthSites.put(ore.key(),sites(own).toString());
        }
        VirtualOres.LOG.info("UI SURFACE DEPTH PASS: default percentage mode, fractional edit/reopen, invalid range rejection, mode switch, preview follows natural terrain");
    }
    private static List<String> sites(List<?> points) {
        return points.stream().map(p -> {
            var s=(local.virtualores.Geology.Sample)p;
            return s.ore().key()+":"+s.x()+","+s.y()+","+s.z();
        }).sorted().toList();
    }
    private static void checkMaterialColors(OreSetupScreen screen) throws ReflectiveOperationException {
        Object preview=field(screen,"preview");
        var color=method(preview,"color",local.virtualores.OreKind.class);
        for(var ore:local.virtualores.OreKind.defaults())
            if((int)color.invoke(preview,ore)!=(0xff000000|ore.color))
                throw new AssertionError("Wrong material color: "+ore.id);
        var rules=(List<local.virtualores.OreKind>)method(screen,"dimensionRules").invoke(screen);
        long seed=(long)field(screen,"seed");
        int lo=(int)field(preview,"minY"),hi=(int)field(preview,"maxY"),span=(int)field(preview,"sampleSpan");
        var actual=new local.virtualores.Geology(seed,rules,(int)field(screen,"geologyVersion"),
                (local.virtualores.DepthHeight)field(preview,"depth"))
                .sampleLayers(0,lo,0,span-1,hi,span-1,1600);
        var activeKeys=rules.stream().filter(r -> r.enabled).map(local.virtualores.OreKind::key).collect(java.util.stream.Collectors.toSet());
        var shown=((List<?>)field(preview,"points")).stream().filter(p -> activeKeys.contains(((local.virtualores.Geology.Sample)p).ore().key())).toList();
        if(!sites(actual).equals(sites(shown)))throw new AssertionError("Trial overlay changed active potential layers");
        // Real preview path, 12 active rules and the user's tall build range. No world changes.
        var ctor=preview.getClass().getDeclaredConstructor();ctor.setAccessible(true);
        Object crowdedPreview=ctor.newInstance();
        var crowded=new java.util.ArrayList<local.virtualores.OreKind>();
        for(var ore:local.virtualores.OreKind.defaults())
            crowded.add(ore.configured(true,ore.minY,ore.maxY,1,12,12,ore.hostId));
        for(String id:List.of("deepslate_zinc_ore","zinc_ore","platinum_ore","deepslate_platinum_ore"))
            crowded.add(local.virtualores.OreKind.custom("virtualores_test:"+id,id));
        method(crowdedPreview,"rebuild",long.class,List.class,int.class,String.class,int.class,int.class)
                .invoke(crowdedPreview,seed,crowded,2,"minecraft:overworld",-464,511);
        var crowdedPoints=(List<?>)field(crowdedPreview,"points");
        if(crowdedPoints.stream().map(p -> ((local.virtualores.Geology.Sample)p).ore().key()).distinct().count()!=12)
            throw new AssertionError("12 enabled ore layers starved each other in tall preview");
        if((int)field(crowdedPreview,"sampleSpan")!=64)
            throw new AssertionError("Tall preview volume cap changed");
        VirtualOres.LOG.info("UI ZINC LAYERS PASS: all 12 enabled materials sampled at Y -464..511; ordinary/deepslate zinc not starved");
        var matrix=local.virtualores.OreKind.custom("virtualores_test:zz_matrix","Matrix");
        int pink=(int)color.invoke(preview,matrix),r=(pink>>>16)&255,g=(pink>>>8)&255,b=pink&255;
        if(r<=g+30 || b<=g+10 || pink==(0xff000000|matrix.color))
            throw new AssertionError("Modded color did not use pink texture: "+Integer.toHexString(pink));
        if((int)color.invoke(preview,matrix.inDimension("virtualores_test:mines"))!=pink)
            throw new AssertionError("Same material repainted in another dimension");
        var helper=Class.forName("local.virtualores.client.OrePreviewColors");
        var extract=helper.getDeclaredMethod("extract",com.mojang.blaze3d.platform.NativeImage.class);extract.setAccessible(true);
        try(var image=new com.mojang.blaze3d.platform.NativeImage(16,16,true)) {
            for(int y=0;y<16;y++)for(int x=0;x<16;x++)image.setPixelRGBA(x,y,0xff777777);
            for(int x=0;x<20;x++)image.setPixelRGBA(x%16,x/16,0xff30c0f0);
            if((int)extract.invoke(null,image)!=0xfff0c030)throw new AssertionError("Mineral flecks lost to host rock / ABGR swapped");
            for(int y=0;y<16;y++)for(int x=0;x<16;x++)image.setPixelRGBA(x,y,0xffbbbbbb);
            if((int)extract.invoke(null,image)!=0xffbbbbbb)throw new AssertionError("Neutral metal was assigned an unrelated hue");
        }
        VirtualOres.LOG.info("UI MATERIAL COLORS PASS: exact vanilla colors, gold yellow, modded pink texture, mineral/host extraction, neutral ores, cross-dimension stability, active sites unchanged");
    }
    private static local.virtualores.OreKind showOnly(OreSetupScreen screen,String block) throws ReflectiveOperationException {
        Object preview=field(screen,"preview");
        var rules=(List<local.virtualores.OreKind>)method(screen,"dimensionRules").invoke(screen);
        var ore=rules.stream().filter(r -> r.blockId.equals(block)).findFirst().orElseThrow();
        method(preview,"hideAll",List.class).invoke(preview,rules);
        method(preview,"toggle",local.virtualores.OreKind.class).invoke(preview,ore);
        setField(screen,"selected",((List<?>)field(screen,"rules")).indexOf(ore));
        setField(screen,"page",rules.indexOf(ore)/(int)field(screen,"pageSize"));
        var rebuild=Screen.class.getDeclaredMethod("rebuildWidgets");rebuild.setAccessible(true);rebuild.invoke(screen);
        return ore;
    }
    private static void checkModdedPixels(OreSetupScreen screen,local.virtualores.OreKind ore) throws ReflectiveOperationException {
        Minecraft mc=Minecraft.getInstance();Object preview=field(screen,"preview");
        int expected=(int)method(preview,"color",local.virtualores.OreKind.class).invoke(preview,ore);
        double scale=mc.getWindow().getGuiScale();
        int left=(int)((int)field(screen,"plotX")*scale),top=(int)(((int)field(screen,"plotY")+21)*scale);
        int right=(int)(((int)field(screen,"plotX")+(int)field(screen,"plotWidth"))*scale);
        int bottom=(int)(((int)field(screen,"plotY")+(int)field(screen,"plotHeight")-18)*scale),pixels=0;
        try(var image=Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            for(int y=top;y<Math.min(bottom,image.getHeight());y++)for(int x=left;x<Math.min(right,image.getWidth());x++) {
                int abgr=image.getPixelRGBA(x,y),argb=(abgr&0xff00ff00)|((abgr&255)<<16)|((abgr>>>16)&255);
                if(argb==expected)pixels++;
            }
        }
        if(pixels<20 || ore.enabled)throw new AssertionError("Disabled modded preview missing from real framebuffer: "+pixels);
        VirtualOres.LOG.info("UI MODDED TRIAL PIXELS PASS: {} texture-colored pixels while generation disabled",pixels);
    }
    private static void checkPan(OreSetupScreen screen) throws ReflectiveOperationException {
        Object preview=field(screen,"preview");
        double px=(int)field(screen,"plotX")+(int)field(screen,"plotWidth")/2.0,
                py=(int)field(screen,"plotY")+(int)field(screen,"plotHeight")/2.0;
        double yaw=(double)field(preview,"yaw"),pitch=(double)field(preview,"pitch");
        double startX=(double)field(preview,"panX"),startY=(double)field(preview,"panY");
        var xy=preview.getClass().getDeclaredMethod("xy",double.class,double.class,double.class,
                int.class,int.class,int.class,int.class);xy.setAccessible(true);
        int[] before=(int[])xy.invoke(preview,48.,128.,48.,0,0,300,200);
        screen.mouseClicked(px,py,2);
        screen.mouseDragged(px+25,py+17,2,25,17);
        int[] after=(int[])xy.invoke(preview,48.,128.,48.,0,0,300,200);
        if(after[0]-before[0]!=25 || after[1]-before[1]!=17)throw new AssertionError("Projection did not follow middle drag");
        screen.mouseDragged(px-15,py-13,2,-40,-30);
        // Captured middle drag continues outside the plot; release always ends it.
        screen.mouseDragged(-5,-5,2,2,3);
        screen.mouseReleased(-5,-5,2);
        if((double)field(preview,"panX")!=startX-13 || (double)field(preview,"panY")!=startY-10)
            throw new AssertionError("Four-direction pan or pointer capture failed");
        screen.mouseDragged(px,py,2,100,100);
        screen.mouseClicked(1,1,2);screen.mouseDragged(px,py,2,100,100);screen.mouseReleased(px,py,2);
        if((double)field(preview,"panX")!=startX-13 || (double)field(preview,"panY")!=startY-10)
            throw new AssertionError("Pan started outside plot or continued after release");
        if((double)field(preview,"yaw")!=yaw || (double)field(preview,"pitch")!=pitch)
            throw new AssertionError("Middle drag rotated the view");
        screen.mouseScrolled(px,py,0,2);
        screen.keyPressed(82,0,0);
        if((double)field(preview,"panX")!=0 || (double)field(preview,"panY")!=0
                || (double)field(preview,"zoom")!=1 || (double)field(preview,"yaw")!=-.65
                || (double)field(preview,"pitch")!=.30)throw new AssertionError("View reset incomplete");
    }
    private static java.lang.reflect.Method method(Object target,String name,Class<?>... parameters) throws ReflectiveOperationException {
        var method=target.getClass().getDeclaredMethod(name,parameters);method.setAccessible(true);return method;
    }
    private static void setField(Object target,String name,Object value) throws ReflectiveOperationException {
        var f=target.getClass().getDeclaredField(name);f.setAccessible(true);f.set(target,value);
    }
    private static void checkRenderCache(OreSetupScreen screen) throws ReflectiveOperationException {
        Object preview=field(screen,"preview"),samples=field(preview,"points");
        var prepare=method(preview,"prepare",int.class,int.class,int.class,int.class);
        var render=method(preview,"render",net.minecraft.client.gui.GuiGraphics.class,
                net.minecraft.client.gui.Font.class,int.class,int.class,int.class,int.class,
                local.virtualores.OreKind.class,int.class,int.class);
        Minecraft mc=Minecraft.getInstance();
        var graphics=new net.minecraft.client.gui.GuiGraphics(mc,mc.renderBuffers().bufferSource());
        setField(preview,"focus",null);
        prepare.invoke(preview,8,58,624,288);
        Object projected=field(preview,"projected"),mesh=field(preview,"mesh");
        long builds=(long)field(preview,"projectionBuilds"),uploads=(long)field(preview,"meshUploads");
        for(int i=0;i<20;i++)render.invoke(preview,graphics,mc.font,8,58,624,288,null,-100-i,-100);
        graphics.flush();
        if(field(preview,"projected")!=projected || field(preview,"mesh")!=mesh
                || (long)field(preview,"projectionBuilds")!=builds || (long)field(preview,"meshUploads")!=uploads)
            throw new AssertionError("Idle/mouse movement rebuilt projection or uploaded mesh");
        for(String name:List.of("yaw","pitch","zoom","panX","panY")) {
            double old=(double)field(preview,name);setField(preview,name,old+.125);
            prepare.invoke(preview,8,58,624,288);
            if((long)field(preview,"projectionBuilds")!=++builds)throw new AssertionError("Stale camera cache: "+name);
            setField(preview,name,old);
            prepare.invoke(preview,8,58,624,288);builds++;
        }
        prepare.invoke(preview,8,58,600,250);
        if((long)field(preview,"projectionBuilds")!=++builds)throw new AssertionError("Resize reused stale mesh");
        setField(preview,"shapes",true);prepare.invoke(preview,8,58,600,250);
        if((long)field(preview,"projectionBuilds")!=++builds)throw new AssertionError("Marker change reused stale mesh");
        setField(preview,"shapes",false);
        // Pixel positions match the old projection, including fractional pan and negative values.
        var xy=method(preview,"xy",double.class,double.class,double.class,int.class,int.class,int.class,int.class);
        for(double offset:new double[]{-.75,.25}) {
            setField(preview,"panX",offset);setField(preview,"panY",-offset);
            double yaw=(double)field(preview,"yaw"),pitch=(double)field(preview,"pitch");
            double span=Math.abs(Math.cos(yaw))+Math.abs(Math.sin(yaw));
            double vertical=Math.abs(Math.cos(pitch))+span*Math.abs(Math.sin(pitch));
            double scale=Math.min(560/span,236/vertical)*(double)field(preview,"zoom");
            for(double[] p:new double[][]{{0,-64,0},{96,319,96},{23.5,-15.5,70.5}}) {
                double dx=(p[0]-48)/96,dy=(p[1]-128)/384,dz=(p[2]-48)/96;
                double a=dx*Math.cos(yaw)-dz*Math.sin(yaw),b=dx*Math.sin(yaw)+dz*Math.cos(yaw);
                int[] actual=(int[])xy.invoke(preview,p[0],p[1],p[2],8,58,624,288);
                if(actual[0]!=320+(int)Math.round(a*scale+offset)
                        || actual[1]!=202+(int)Math.round(-(dy*Math.cos(pitch)-b*Math.sin(pitch))*scale-offset))
                    throw new AssertionError("Optimized projection changed pixel rounding");
            }
        }
        screen.keyPressed(82,0,0);prepare.invoke(preview,8,58,624,288);
        // Cached hit testing retains exact ore identity/coordinates.
        Object target=((List<?>)field(preview,"projected")).stream()
                .filter(p -> {try {return (int)field(p,"x")>20 && (int)field(p,"x")<600
                        && (int)field(p,"y")>85 && (int)field(p,"y")<320;}
                    catch(ReflectiveOperationException e){throw new RuntimeException(e);}}).findFirst().orElseThrow();
        var hover=method(preview,"updateHover",int.class,int.class,int.class,int.class,int.class,int.class);
        hover.invoke(preview,8,58,624,288,field(target,"x"),field(target,"y"));
        Object hit=field(preview,"hovered");
        if(hit==null || !field(hit,"x").equals(field(target,"x")) || !field(hit,"y").equals(field(target,"y"))
                || ((List<?>)field(preview,"hoverText")).size()!=5)throw new AssertionError("Marker hit test lost identity");
        Object tooltip=field(preview,"hoverText");
        hover.invoke(preview,8,58,624,288,field(target,"x"),field(target,"y"));
        if(field(preview,"hoverText")!=tooltip)throw new AssertionError("Idle tooltip recreated");
        hover.invoke(preview,8,58,624,288,-100,-100);
        if(field(preview,"hovered")!=null)throw new AssertionError("Hover remained outside plot");
        var rules=(List<local.virtualores.OreKind>)method(screen,"dimensionRules").invoke(screen);
        Object originalShown=method(preview,"visiblePoints").invoke(preview);
        method(preview,"toggle",local.virtualores.OreKind.class).invoke(preview,rules.getFirst());
        if(((List<?>)method(preview,"visiblePoints").invoke(preview)).size()>=((List<?>)originalShown).size())
            throw new AssertionError("Filter cache not invalidated");
        var hidden=java.util.Set.copyOf((java.util.Set<?>)field(preview,"hidden"));
        method(preview,"isolate",String.class).invoke(preview,rules.getFirst().key());
        var isolated=(List<?>)method(preview,"visiblePoints").invoke(preview);
        if(isolated.isEmpty() || isolated.stream().anyMatch(p -> !((local.virtualores.Geology.Sample)p).ore().key().equals(rules.getFirst().key())))
            throw new AssertionError("Hover must show even a hidden ore, and only that ore");
        prepare.invoke(preview,8,58,624,288);
        long isolatedBuilds=(long)field(preview,"projectionBuilds");
        method(preview,"isolate",String.class).invoke(preview,rules.getFirst().key());
        prepare.invoke(preview,8,58,624,288);
        if((long)field(preview,"projectionBuilds")!=isolatedBuilds)throw new AssertionError("Stationary hover rebuilt mesh");
        method(preview,"isolate",String.class).invoke(preview,(Object)null);
        if(!hidden.equals(field(preview,"hidden")) || !sites((List<?>)originalShown).containsAll(sites((List<?>)method(preview,"visiblePoints").invoke(preview))))
            throw new AssertionError("Hover changed persistent filters");
        method(preview,"hideAll",List.class).invoke(preview,rules);prepare.invoke(preview,8,58,624,288);
        if(!((List<?>)field(preview,"projected")).isEmpty())throw new AssertionError("Hidden markers retained in mesh");
        method(preview,"showAll").invoke(preview);prepare.invoke(preview,8,58,624,288);
        if(((List<?>)field(preview,"projected")).isEmpty())throw new AssertionError("Show-all did not rebuild mesh");
        setField(preview,"panX",100000.);prepare.invoke(preview,8,58,624,288);
        if(!((List<?>)field(preview,"projected")).isEmpty())throw new AssertionError("Offscreen markers were not culled");
        screen.keyPressed(82,0,0);prepare.invoke(preview,8,58,624,288);
        Object oldMesh=field(preview,"mesh"),buffer=field(oldMesh,"buffer");
        screen.removed();screen.removed();
        if(field(preview,"mesh")!=null || !((com.mojang.blaze3d.vertex.VertexBuffer)buffer).isInvalid())
            throw new AssertionError("Screen removal leaked GPU buffer");
        prepare.invoke(preview,8,58,624,288);
        if(field(preview,"mesh")==oldMesh || field(preview,"points")!=samples)
            throw new AssertionError("Reopening failed to recreate buffer or regenerated geology");
        var rebuild=method(preview,"rebuild",long.class,List.class,int.class,String.class,int.class,int.class,local.virtualores.DepthHeight.class);
        long seed=(long)field(screen,"seed");
        var depthFor=method(screen,"depthFor",String.class,long.class);
        rebuild.invoke(preview,seed,rules,2,"minecraft:overworld",-64,319,depthFor.invoke(screen,"minecraft:overworld",seed));
        if(field(preview,"points")!=samples)throw new AssertionError("Identical rules regenerated data");
        rebuild.invoke(preview,seed+1,rules,2,"minecraft:overworld",-64,319,depthFor.invoke(screen,"minecraft:overworld",seed+1));
        if(field(preview,"cachedView")!=null || field(preview,"shown")!=null)
            throw new AssertionError("New geology retained render caches");
        rebuild.invoke(preview,seed,rules,2,"minecraft:overworld",-64,319,depthFor.invoke(screen,"minecraft:overworld",seed));
        if(!sites((List<?>)samples).equals(sites((List<?>)field(preview,"points"))))throw new AssertionError("Render optimization changed deterministic data");
        graphics.flush();
        VirtualOres.LOG.info("UI RENDER CACHE PASS: idle reuse, camera/viewport/shape/filter invalidation, rounding, transient isolation, hover, offscreen culling, GPU release/reopen, stable samples");
    }
    /** End-to-end preview submission + GPU completion, not whole-game FPS. Same workload before/after. */
    private static void benchmarkPreview(OreSetupScreen screen) throws ReflectiveOperationException {
        Object preview=field(screen,"preview");
        var render=preview.getClass().getDeclaredMethod("render",net.minecraft.client.gui.GuiGraphics.class,
                net.minecraft.client.gui.Font.class,int.class,int.class,int.class,int.class,
                local.virtualores.OreKind.class,int.class,int.class);
        render.setAccessible(true);
        var yaw=preview.getClass().getDeclaredField("yaw");yaw.setAccessible(true);
        var pan=preview.getClass().getDeclaredField("panX");pan.setAccessible(true);
        var shapes=preview.getClass().getDeclaredField("shapes");shapes.setAccessible(true);
        double oldYaw=yaw.getDouble(preview),oldPan=pan.getDouble(preview);
        boolean oldShapes=shapes.getBoolean(preview);
        Minecraft mc=Minecraft.getInstance();
        var graphics=new net.minecraft.client.gui.GuiGraphics(mc,mc.renderBuffers().bufferSource());
        try {
            for(String mode:List.of("idle","rotate","pan","shapes")) {
                shapes.setBoolean(preview,mode.equals("shapes"));
                long start=0;
                for(int i=-5;i<20;i++) {
                    if(i==0) {org.lwjgl.opengl.GL11.glFinish();start=System.nanoTime();}
                    if(mode.equals("rotate"))yaw.setDouble(preview,yaw.getDouble(preview)-.012);
                    if(mode.equals("pan"))pan.setDouble(preview,pan.getDouble(preview)+1);
                    render.invoke(preview,graphics,mc.font,8,58,624,288,null,-100,-100);
                    graphics.flush();
                }
                org.lwjgl.opengl.GL11.glFinish();
                VirtualOres.LOG.info("UI PERF {}: {} ms/frame; {} sampled points; 20 frames, 624x288 GUI",
                        mode,String.format(java.util.Locale.ROOT,"%.3f",(System.nanoTime()-start)/20e6),
                        ((List<?>)field(preview,"points")).size());
            }
        } finally {yaw.setDouble(preview,oldYaw);pan.setDouble(preview,oldPan);shapes.setBoolean(preview,oldShapes);}
    }
    /** Inspect actual framebuffer pixels: cache assertions alone cannot detect a clipped GPU draw. */
    private static void checkPreviewPixels(OreSetupScreen screen) throws ReflectiveOperationException {
        Minecraft mc=Minecraft.getInstance();Object preview=field(screen,"preview");
        var color=method(preview,"color",local.virtualores.OreKind.class);
        var rules=(List<?>)field(screen,"rules");
        java.util.Set<Integer> expected=new java.util.HashSet<>(),seen=new java.util.HashSet<>();
        for(int i=0;i<8;i++)expected.add((int)color.invoke(preview,rules.get(i)));
        double scale=mc.getWindow().getGuiScale();
        int x=(int)((int)field(screen,"plotX")*scale),y=(int)(((int)field(screen,"plotY")+21)*scale);
        int right=(int)(((int)field(screen,"plotX")+(int)field(screen,"plotWidth"))*scale);
        int bottom=(int)(((int)field(screen,"plotY")+(int)field(screen,"plotHeight")-18)*scale);
        int colored=0,grid=0;
        try(var image=Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            for(int yy=y;yy<Math.min(bottom,image.getHeight());yy++)for(int xx=x;xx<Math.min(right,image.getWidth());xx++) {
                int abgr=image.getPixelRGBA(xx,yy);
                int argb=(abgr&0xff00ff00)|((abgr&0xff)<<16)|((abgr>>>16)&0xff);
                if(expected.contains(argb)){seen.add(argb);colored++;}
                if(argb==0xff34434f || argb==0xff536674)grid++;
            }
        }
        if(seen.isEmpty() || colored<100 || grid<100)
            throw new AssertionError("GPU framebuffer missing geometry: colors="+seen.size()+", markers="+colored+", grid="+grid);
        VirtualOres.LOG.info("UI GPU COMBINED: {} material colors, {} marker pixels, {} grid pixels, shapes={}",seen.size(),colored,grid,field(preview,"shapes"));
    }
    private static void startSelectedPixels(OreSetupScreen screen,int nextStage) throws ReflectiveOperationException {
        pixelIndex=0;pixelReturn=nextStage;pixelSelection=(int)field(screen,"selected");
        pixelSamples=field(field(screen,"preview"),"points");
        setField(screen,"selected",0);stage=22;wait=4;
    }
    /** Read a real rendered frame after selection, not an out-of-frame draw in ClientTickEvent. */
    private static void checkSelectedPixels(OreSetupScreen screen) throws ReflectiveOperationException {
        Minecraft mc=Minecraft.getInstance();Object preview=field(screen,"preview");
        var rules=(List<local.virtualores.OreKind>)field(screen,"rules");
        var ore=rules.get(pixelIndex);
        if(!ore.key().equals(field(preview,"focus")))throw new AssertionError("Selection frame not rendered: "+ore.id);
        int ink=(int)method(preview,"color",local.virtualores.OreKind.class).invoke(preview,ore),pixels=0;
        double scale=mc.getWindow().getGuiScale();
        int x=(int)((int)field(screen,"plotX")*scale),y=(int)(((int)field(screen,"plotY")+21)*scale);
        int right=(int)(((int)field(screen,"plotX")+(int)field(screen,"plotWidth"))*scale);
        int bottom=(int)(((int)field(screen,"plotY")+(int)field(screen,"plotHeight")-18)*scale);
        try(var image=Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            for(int yy=y;yy<Math.min(bottom,image.getHeight());yy++)for(int xx=x;xx<Math.min(right,image.getWidth());xx++) {
                int abgr=image.getPixelRGBA(xx,yy);
                int argb=(abgr&0xff00ff00)|((abgr&255)<<16)|((abgr>>>16)&255);
                if(argb==ink)pixels++;
            }
        }
        if(pixels<20)throw new AssertionError("Selected ore obscured by other potential layers: "+ore.id+" pixels="+pixels);
        var projected=(List<?>)field(preview,"projected");
        if(projected.isEmpty() || !((local.virtualores.Geology.Sample)field(projected.getLast(),"point")).ore().key().equals(ore.key()))
            throw new AssertionError("Selected material not drawn last: "+ore.id);
        if(field(preview,"points")!=pixelSamples)throw new AssertionError("Selecting a layer regenerated potential positions");
        VirtualOres.LOG.info("UI GPU SELECTED: {} = {} pixels with all layers on",ore.id,pixels);
        if(++pixelIndex<8){setField(screen,"selected",pixelIndex);wait=4;}
        else {
            setField(screen,"selected",pixelSelection);stage=pixelReturn;wait=4;
            VirtualOres.LOG.info("UI GPU PIXELS PASS: all 8 materials visible on selection in real frames with all layers on; shapes={}",field(preview,"shapes"));
        }

    }
    private static java.util.Set<?> hoverHidden;
    private static List<?> hoverRules;
    private static Object hoverSamples;
    private static String hoverKey;
    private static void movePointer(Screen screen,int x,int y) {
        pointerScreen=screen;pointerFrames=0;pointerDeadline=System.nanoTime()+10_000_000_000L;
        pointerTargetX=x;pointerTargetY=y;
        warpPointer();
    }
    private static void warpPointer() {
        var window=Minecraft.getInstance().getWindow();
        // Focus delivery can be asynchronous; retry only native input, never hover state.
        org.lwjgl.glfw.GLFW.glfwFocusWindow(window.getWindow());
        org.lwjgl.glfw.GLFW.glfwPollEvents();
        org.lwjgl.glfw.GLFW.glfwSetCursorPos(window.getWindow(),
                pointerTargetX*(double)window.getScreenWidth()/pointerScreen.width,
                pointerTargetY*(double)window.getScreenHeight()/pointerScreen.height);
        pointerRetryAt=System.nanoTime()+500_000_000L;
    }
    private static void startHoverCheck(OreSetupScreen screen) throws ReflectiveOperationException {
        Object preview=field(screen,"preview");
        hoverRules=List.copyOf((List<?>)field(screen,"rules"));hoverSamples=field(preview,"points");
        var row=((List<?>)field(screen,"oreRows")).getFirst();
        var ore=(local.virtualores.OreKind)hoverRules.get((int)field(row,"index"));hoverKey=ore.key();
        // Hover also works when the inspected layer was persistently hidden.
        if((boolean)method(preview,"visible",local.virtualores.OreKind.class).invoke(preview,ore))
            method(preview,"toggle",local.virtualores.OreKind.class).invoke(preview,ore);
        hoverHidden=java.util.Set.copyOf((java.util.Set<?>)field(preview,"hidden"));
        Button button=(Button)field(row,"button");
        movePointer(screen,button.getX()+button.getWidth()/2,button.getY()+button.getHeight()/2);
    }
    private static void checkHoverFrame(OreSetupScreen screen,boolean isolated) throws ReflectiveOperationException {
        Object preview=field(screen,"preview");
        if(isolated?!hoverKey.equals(field(preview,"isolatedKey")):field(preview,"isolatedKey")!=null)
            throw new AssertionError("Pointer isolation did not follow real cursor; isolated="+isolated+
                    ", expected="+hoverKey+", actual="+field(preview,"isolatedKey")+", frame cursor="+lastFrameX+","+lastFrameY);
        var shown=(List<?>)method(preview,"visiblePoints").invoke(preview);
        var projected=(List<?>)field(preview,"projected");
        if(isolated) {
            if(shown.isEmpty() || shown.stream().anyMatch(p -> !((local.virtualores.Geology.Sample)p).ore().key().equals(hoverKey))
                    || projected.stream().anyMatch(p -> {try {return !((local.virtualores.Geology.Sample)field(p,"point")).ore().key().equals(hoverKey);}
                        catch(ReflectiveOperationException e){throw new RuntimeException(e);}}))
                throw new AssertionError("Other ore layers leaked into hover mesh");
            var ore=((local.virtualores.Geology.Sample)shown.getFirst()).ore();
            // Actual screenshot must contain the isolated material, not just a correct Java list.
            checkLayerPixels(screen,ore);
        } else {
            var expected=((List<?>)hoverSamples).stream().filter(p -> !hoverHidden.contains(((local.virtualores.Geology.Sample)p).ore().key())).toList();
            if(!sites(shown).equals(sites(expected)))throw new AssertionError("Leaving hover did not restore exact filtered sites");
        }
        if(!hoverHidden.equals(field(preview,"hidden")) || !hoverRules.equals(field(screen,"rules")) || hoverSamples!=field(preview,"points"))
            throw new AssertionError("Hover changed filters, generation, or sample identity");
        VirtualOres.LOG.info("UI HOVER {} PASS: real cursor/frame, fullscreen={}, filters and generation unchanged",isolated?"ISOLATE":"RESTORE",field(screen,"fullscreen"));
    }
    private static void checkLayerPixels(OreSetupScreen screen,local.virtualores.OreKind ore) throws ReflectiveOperationException {
        var mc=Minecraft.getInstance();var preview=field(screen,"preview");
        int ink=(int)method(preview,"color",local.virtualores.OreKind.class).invoke(preview,ore),pixels=0;
        double scale=mc.getWindow().getGuiScale();
        int left=(int)((int)field(screen,"plotX")*scale),right=(int)(((int)field(screen,"plotX")+(int)field(screen,"plotWidth"))*scale);
        int top=(int)(((int)field(screen,"plotY")+21)*scale),bottom=(int)(((int)field(screen,"plotY")+(int)field(screen,"plotHeight")-18)*scale);
        try(var image=Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            for(int y=top;y<bottom;y++)for(int x=left;x<right;x++) {
                int abgr=image.getPixelRGBA(x,y),argb=(abgr&0xff00ff00)|((abgr&255)<<16)|((abgr>>>16)&255);
                if(argb==ink)pixels++;
            }
        }
        if(pixels<20)throw new AssertionError("Isolated hover missing in framebuffer: "+pixels);
    }
    private static void checkCompactLayout(OreSetupScreen screen) throws ReflectiveOperationException {
        var buttons=screen.children().stream().filter(x -> x instanceof Button).map(x -> (Button)x).toList();
        for(int i=0;i<buttons.size();i++) {
            var a=buttons.get(i);
            if(a.getX()<0 || a.getY()<0 || a.getX()+a.getWidth()>screen.width || a.getY()+a.getHeight()>screen.height
                    || a.getWidth()<1 || a.getHeight()>18)
                throw new AssertionError("Compact control out of bounds/oversized: "+a.getMessage().getString()+" at "+screen.width+"x"+screen.height);
            if(a.getMessage().getString().contains("таблица") || a.getMessage().getString().equals("3D"))throw new AssertionError("Removed table toggle remains");
            for(int j=i+1;j<buttons.size();j++) {
                var b=buttons.get(j);
                if(a.getX()<b.getX()+b.getWidth() && a.getX()+a.getWidth()>b.getX()
                        && a.getY()<b.getY()+b.getHeight() && a.getY()+a.getHeight()>b.getY())
                    throw new AssertionError("Overlapping controls: "+a.getMessage().getString()+" / "+b.getMessage().getString());
            }
        }
        if(!(boolean)field(screen,"fullscreen") && screen.width==640 && screen.height==400) {
            int area=(int)field(screen,"plotWidth")*(int)field(screen,"plotHeight");
            if(area<135000)throw new AssertionError("Compact viewport failed to gain space: "+area);
        }
        VirtualOres.LOG.info("UI COMPACT LAYOUT PASS: {}x{}, plot {}x{}, controls <=18px, no overlaps or table",screen.width,screen.height,field(screen,"plotWidth"),field(screen,"plotHeight"));
    }
    private static Screen blockPicker() {
        Screen screen=Minecraft.getInstance().screen;
        if(screen==null || !screen.getClass().getSimpleName().equals("BlockPickerScreen"))
            throw new AssertionError("Block picker did not open: "+screen);
        return screen;
    }
    private static void searchBlocks(String query) throws ReflectiveOperationException {
        ((EditBox)field(blockPicker(),"search")).setValue(query);
    }
    private static void chooseBlock(String id) {
        Screen screen=blockPicker();
        Button row=screen.children().stream().filter(x -> x instanceof Button).map(x -> (Button)x)
                .filter(b -> b.getMessage().getString().endsWith(" · "+id)).findFirst()
                .orElseThrow(() -> new AssertionError("Missing block choice "+id));
        screen.mouseClicked(row.getX()+row.getWidth()/2.0,row.getY()+row.getHeight()/2.0,0);
    }
    private static void checkPickerBounds(Screen screen) {
        var widgets=screen.children().stream().filter(x -> x instanceof net.minecraft.client.gui.components.AbstractWidget)
                .map(x -> (net.minecraft.client.gui.components.AbstractWidget)x).toList();
        for(int i=0;i<widgets.size();i++) {
            var a=widgets.get(i);
            if(a.getX()<0 || a.getY()<0 || a.getX()+a.getWidth()>screen.width || a.getY()+a.getHeight()>screen.height)
                throw new AssertionError("Block picker widget out of bounds");
            for(int j=i+1;j<widgets.size();j++) {
                var b=widgets.get(j);
                if(a.getX()<b.getX()+b.getWidth() && a.getX()+a.getWidth()>b.getX()
                        && a.getY()<b.getY()+b.getHeight() && a.getY()+a.getHeight()>b.getY())
                    throw new AssertionError("Block picker widgets overlap");
            }
        }
    }
    private static void checkBlockCatalog(boolean host) throws ReflectiveOperationException {
        Screen picker=blockPicker();
        var choices=(List<?>)field(picker,"choices");
        var ids=new java.util.HashSet<String>();
        for(Object choice:choices) {
            String id=(String)field(choice,"id");ids.add(id);
            if(!id.startsWith("#"))local.virtualores.OreBlocks.requireBlock(id);
        }
        if(ids.contains("minecraft:air") || ids.contains("minecraft:water") || ids.contains("minecraft:chest")
                || !ids.contains("virtualores_test:zz_matrix") || !ids.contains("minecraft:netherrack")
                || ids.contains("#minecraft:base_stone_overworld")!=host)
            throw new AssertionError("Block picker registry/validation/group support incorrect");
        checkPickerBounds(picker);
        click(picker,"›");
        if((int)field(picker,"page")!=1)throw new AssertionError("Block picker next page failed");
        picker.mouseScrolled((int)field(picker,"left")+10,85,0,1);
        if((int)field(picker,"page")!=0)throw new AssertionError("Block picker wheel failed");
        searchBlocks("no_such_block_74817");
        if(!((List<?>)field(picker,"matches")).isEmpty() || !((List<?>)field(picker,"rows")).isEmpty())
            throw new AssertionError("Empty search retained block buttons");
        searchBlocks(net.minecraft.world.level.block.Blocks.NETHERRACK.getName().getString());
        if(((List<?>)field(picker,"matches")).stream().noneMatch(c -> {
            try {return field(c,"id").equals("minecraft:netherrack");}
            catch(ReflectiveOperationException e){throw new RuntimeException(e);}
        }))throw new AssertionError("Localized block-name search failed");
        searchBlocks("VIRTUALORES_TEST:ZZ_MATRIX");
        if(((List<?>)field(picker,"matches")).size()!=1)throw new AssertionError("Modded namespace/case search failed");
    }
    private static void checkEditorDraft(Screen screen,String host) throws ReflectiveOperationException {
        if(!((EditBox)field(screen,"lo")).getValue().equals("-45")
                || !((EditBox)field(screen,"hi")).getValue().equals("-12")
                || !((EditBox)field(screen,"chance")).getValue().equals("33.25")
                || !((EditBox)field(screen,"host")).getValue().equals(host))
            throw new AssertionError("Block picker lost editor draft or selected host");
        if(!((EditBox)field(screen,"host")).getMessage().getString().equals("В каком блоке появляется"))
            throw new AssertionError("Host label was not renamed");
    }
    private static void checkCreationButton(CreateWorldScreen screen) throws ReflectiveOperationException {
        var manager=(net.minecraft.client.gui.components.tabs.TabManager)field(screen,"tabManager");
        var widgets=new java.util.ArrayList<net.minecraft.client.gui.components.AbstractWidget>();
        manager.getCurrentTab().visitChildren(widgets::add);
        var button=widgets.getLast();
        var previous=widgets.get(widgets.size()-2);
        var before=widgets.get(widgets.size()-3);
        int gap=previous.getY()-before.getBottom();
        if(!button.getMessage().getString().startsWith("Виртуальные руды")
                || button.getX()!=previous.getX() || button.getWidth()!=previous.getWidth()
                || button.getHeight()!=previous.getHeight() || gap<0 || button.getY()-previous.getBottom()!=gap)
            throw new AssertionError("World entry is not the next native grid row with matching dimensions and spacing");
        var footer=screen.children().stream().filter(x -> x instanceof Button).map(x -> (Button)x)
                .filter(b -> b.getMessage().getString().equals(Component.translatable("selectWorld.create").getString()))
                .findFirst().orElseThrow();
        if(button.getY()<0 || button.getBottom()>footer.getY())throw new AssertionError("World entry overlaps footer; screen="
                +screen.width+"x"+screen.height+", entry="+button.getY()+".."+button.getBottom()+", footer="+footer.getY());
        var navigation=(net.minecraft.client.gui.components.tabs.TabNavigationBar)field(screen,"tabNavigationBar");
        for(int tab:List.of(1,2)) {
            navigation.selectTab(tab,false);
            if(screen.children().stream().anyMatch(x -> x==button))throw new AssertionError("Game-tab entry leaked to another tab");
        }
        navigation.selectTab(0,false);
        long count=screen.children().stream().filter(x -> x instanceof Button b
                && b.getMessage().getString().startsWith("Виртуальные руды")).count();
        if(count!=1)throw new AssertionError("Tab navigation lost or duplicated world entry");
        VirtualOres.LOG.info("UI WORLD ENTRY FLOW PASS: {}x{}, x={}, y={}, width={}, height={}, native gap={}",
                screen.width,screen.height,button.getX(),button.getY(),button.getWidth(),button.getHeight(),gap);
    }
    private static OreSetupScreen checkModeDraft(OreSetupScreen screen) throws ReflectiveOperationException {
        Minecraft mc=Minecraft.getInstance();
        Object naturalTerrain=field(field(screen,"preview"),"depth");
        if(!(boolean)field(screen,"enabled"))throw new AssertionError("Creation UI did not default to enabled");
        click(screen,"Режим:");screen.onClose();
        if(!CreationSetup.profile(creation).enabled())throw new AssertionError("Cancelled disabled draft leaked to profile");
        click(creation,"Виртуальные руды");screen=(OreSetupScreen)mc.screen;
        if(field(field(screen,"preview"),"depth")!=naturalTerrain)
            throw new AssertionError("Reopening setup regenerated the natural terrain context");
        if(!(boolean)field(screen,"enabled"))throw new AssertionError("Reopening cancelled draft lost enabled default");
        click(screen,"Режим:");click(screen,"Сохранить");
        if(CreationSetup.profile(creation).enabled())throw new AssertionError("Explicit disabled draft was not saved");
        click(creation,"Виртуальные руды");screen=(OreSetupScreen)mc.screen;
        if((boolean)field(screen,"enabled"))throw new AssertionError("Reopening explicitly disabled draft enabled it");
        click(screen,"Режим:");click(screen,"Сохранить");click(creation,"Виртуальные руды");
        VirtualOres.LOG.info("UI DEFAULT MODE PASS: enabled default, cancel isolation, explicit opt-out preserved on reopen");
        return (OreSetupScreen)mc.screen;
    }
    private static void checkDefaultWorld(net.minecraft.server.MinecraftServer server) throws java.io.IOException {
        var level=server.overworld();var runtime=VirtualOres.world(level);
        if(runtime==null || !VirtualOres.enabled(level)
                || !runtime.settings.profile().save().equals(local.virtualores.OreProfile.defaults().save()))
            throw new AssertionError("Unedited new world did not start with enabled default profile");
        var chunk=level.getChunkAt(level.getSharedSpawnPos());
        if(!chunk.hasData(VirtualOres.LEDGER))throw new AssertionError("Initial spawn chunk was generated before activation");
        for(int i=0;i<64 && runtime.ledger(chunk)==null;i++)runtime.tick();
        if(runtime.ledger(chunk)==null)throw new AssertionError("Initial spawn chunk did not finalize");
        if(!runtime.ledger(chunk).naturalExposure)throw new AssertionError("New spawn chunk did not opt into natural exposure");
        int visible=0;
        var position=new net.minecraft.core.BlockPos.MutableBlockPos();
        for(int dx=-2;dx<=2;dx++)for(int dz=-2;dz<=2;dz++) {
            var terrain=level.getChunkSource().getChunkNow(chunk.getPos().x+dx,chunk.getPos().z+dz);
            var ledger=runtime.ledger(terrain);
            if(ledger==null || !ledger.naturalExposure)continue;
            for(int y=level.getMinBuildHeight();y<level.getMaxBuildHeight();y++)
                for(int x=0;x<16;x++)for(int z=0;z<16;z++) {
                    position.set(terrain.getPos().getMinBlockX()+x,y,terrain.getPos().getMinBlockZ()+z);
                    if(!runtime.palette.ore(terrain.getBlockState(position)))continue;
                    if(!runtime.spent(ledger,position))throw new AssertionError("Natural world ore missing exhaustion bit");
                    for(var direction:net.minecraft.core.Direction.values()) {
                        var neighbor=position.relative(direction);var adjacent=runtime.loadedChunk(neighbor);
                        if(adjacent==null)continue;
                        var state=adjacent.getBlockState(neighbor);
                        if(state.isAir() || !state.getFluidState().isEmpty()) {visible++;break;}
                    }
                }
        }
        if(visible==0)throw new AssertionError("No naturally visible ore in actual new-world spawn terrain");
        VirtualOres.LOG.info("UI NATURAL EXPOSURE WORLD PASS: {} real ore blocks exposed beside air/fluid in loaded spawn terrain; exhaustion persisted",visible);
        var root=server.getCommands().getDispatcher().getRoot().getChild("vore");
        if(root==null || root.getChild("enable")!=null || root.getChild("disable")!=null)
            throw new AssertionError("Test activation commands remain in real server dispatcher");
        var path=server.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).resolve("data/virtualores_settings.dat");
        var nbt=net.minecraft.nbt.NbtIo.readCompressed(path,net.minecraft.nbt.NbtAccounter.unlimitedHeap());
        if(!local.virtualores.WorldSettings.load(nbt.getCompound("data"),level.registryAccess()).enabled())
            throw new AssertionError("Pre-server default profile was not written as enabled");
        VirtualOres.LOG.info("UI DEFAULT WORLD PASS: created without opening setup or activation commands; enabled persisted profile and initial spawn ledger; toggle commands absent");
    }
    private static void capture(String name) {
        Minecraft mc=Minecraft.getInstance();
        Screenshot.grab(mc.gameDirectory,name+".png",mc.getMainRenderTarget(),c -> VirtualOres.LOG.info("UI CAPTURE {}: {}",name,c.getString()));
    }
    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        if(!Boolean.getBoolean("virtualores.uiSmoke"))return;
        Minecraft mc=Minecraft.getInstance();
        if(++ticks>12000){VirtualOres.LOG.error("UI SMOKE FAILED: timeout at stage {} screen {}",stage,mc.screen);mc.stop();return;}
        if(wait-->0)return;
        try {
            // Slow terrain work can run several catch-up ticks before a frame. Wait for real rendering,
            // not just ticks, before checking native-cursor isolation and its framebuffer.
            if(pointerScreen!=null) {
                if(pointerFrames<2) {
                    long now=System.nanoTime();
                    if(now>pointerDeadline)throw new AssertionError("Real cursor did not reach target "
                            +pointerTargetX+","+pointerTargetY+"; last frame="+lastFrameX+","+lastFrameY);
                    if(now>=pointerRetryAt)warpPointer();
                    return;
                }
                pointerScreen=null;
            }
            if(stage==0 && (mc.screen instanceof TitleScreen || mc.screen instanceof AccessibilityOnboardingScreen)) {
                mc.options.guiScale().set(2);mc.options.pauseOnLostFocus=false;mc.resizeDisplay();
                stage=1;CreateWorldScreen.openFresh(mc,mc.screen);wait=40;
            } else if(stage==1 && mc.screen instanceof CreateWorldScreen screen) {
                creation=screen;screen.getUiState().setName("Virtual Ores UI Smoke "+System.currentTimeMillis());
                screen.getUiState().setSeed("20261226");screen.getUiState().setAllowCommands(true);
                checkCreationButton(screen);mc.options.guiScale().set(3);mc.resizeDisplay();stage=100;wait=8;
            } else if(stage==100 && mc.screen instanceof CreateWorldScreen screen) {
                checkCreationButton(screen);capture("23-world-entry-native-small-gui");
                mc.options.guiScale().set(2);mc.resizeDisplay();stage=101;wait=8;
            } else if(stage==101 && mc.screen instanceof CreateWorldScreen screen) {
                checkCreationButton(screen);capture("01-world-entry");
                if(!CreationSetup.profile(screen).enabled())throw new AssertionError("Unopened creation profile must default to enabled");
                click(screen,Component.translatable("selectWorld.create").getString());stage=110;wait=100;
            } else if(stage==110 && mc.level!=null && mc.getSingleplayerServer()!=null) {
                var server=mc.getSingleplayerServer();stage=111;
                server.execute(() -> {
                    try {
                        checkDefaultWorld(server);
                        mc.execute(() -> {mc.level.disconnect();mc.disconnect(new TitleScreen());stage=112;wait=20;});
                    } catch(Throwable e) {VirtualOres.LOG.error("UI SMOKE FAILED default world",e);mc.execute(mc::stop);}
                });
            } else if(stage==112 && mc.screen instanceof TitleScreen && mc.getSingleplayerServer()==null) {
                CreateWorldScreen.openFresh(mc,mc.screen);stage=113;wait=40;
            } else if(stage==113 && mc.screen instanceof CreateWorldScreen screen) {
                creation=screen;screen.getUiState().setName("Virtual Ores Custom UI Smoke "+System.currentTimeMillis());
                screen.getUiState().setSeed("20261226");screen.getUiState().setAllowCommands(true);
                checkCreationButton(screen);click(screen,"Виртуальные руды");stage=2;wait=40;
            } else if(stage==2 && mc.screen instanceof OreSetupScreen screen) {
                var current=checkModeDraft(screen);
                checkDimensions(current);checkDepthUI(current);checkMaterialColors(current);checkPreview(current);checkRenderCache(current);benchmarkPreview(current);capture("02-geology-preview");
                setField(current,"selected",0);click(current,"Параметры…");stage=114;wait=8;
            } else if(stage==114) {
                if(!(boolean)field(mc.screen,"relative"))throw new AssertionError("Percentage editor capture has wrong mode");
                capture("24-percentage-depth-editor");mc.options.guiScale().set(3);mc.resizeDisplay();stage=115;wait=8;
            } else if(stage==115) {
                capture("25-percentage-depth-editor-small-gui");
                mc.options.guiScale().set(2);mc.resizeDisplay();mc.screen.onClose();
                click(mc.screen,"Добавить ID");stage=3;wait=20;
            } else if(stage==3 && mc.screen!=null && mc.screen.getClass().getSimpleName().equals("AddOreScreen")) {
                click(mc.screen,"Выбрать…");stage=30;wait=8;
            } else if(stage==30) {
                checkBlockCatalog(false);searchBlocks("minecraft:emerald_block");stage=31;wait=8;
            } else if(stage==31) {
                capture("19-ore-block-picker");chooseBlock("minecraft:emerald_block");
                if(!((EditBox)field(mc.screen,"id")).getValue().equals("minecraft:emerald_block"))
                    throw new AssertionError("Ore picker failed to fill ID");
                click(mc.screen,"Добавить");stage=4;wait=20;
            } else if(stage==4 && mc.screen instanceof OreSetupScreen screen) {
                click(screen,"Параметры");stage=5;wait=20;
            } else if(stage==5 && mc.screen!=null && mc.screen.getClass().getSimpleName().equals("RuleEditorScreen")) {
                Screen screen=mc.screen;
                if((boolean)field(screen,"relative"))click(screen,"Высота:");
                ((EditBox)field(screen,"lo")).setValue("-45");((EditBox)field(screen,"hi")).setValue("-12");
                ((EditBox)field(screen,"chance")).setValue("33.25");
                click(screen,"Выбрать…");stage=32;wait=8;
            } else if(stage==32) {
                checkBlockCatalog(true);searchBlocks("#minecraft:base_stone_overworld");stage=33;wait=8;
            } else if(stage==33) {
                capture("20-host-block-group");chooseBlock("#minecraft:base_stone_overworld");
                checkEditorDraft(mc.screen,"#minecraft:base_stone_overworld");
                click(mc.screen,"Выбрать…");searchBlocks("minecraft:netherrack");
                mc.options.guiScale().set(3);mc.resizeDisplay();stage=34;wait=10;
            } else if(stage==34) {
                Screen picker=blockPicker();checkPickerBounds(picker);
                if(!((EditBox)field(picker,"search")).getValue().equals("minecraft:netherrack")
                        || ((List<?>)field(picker,"matches")).size()!=1)
                    throw new AssertionError("Picker resize lost search/results");
                capture("21-host-block-picker-small-gui");chooseBlock("minecraft:netherrack");
                checkEditorDraft(mc.screen,"minecraft:netherrack");
                click(mc.screen,"Выбрать…");searchBlocks("virtualores_test:zz_matrix");stage=35;wait=8;
            } else if(stage==35) {
                capture("22-modded-block-picker");blockPicker().keyPressed(256,0,0);
                checkEditorDraft(mc.screen,"minecraft:netherrack");
                click(mc.screen,"Выбрать…");searchBlocks("minecraft:stone");chooseBlock("minecraft:stone");
                checkEditorDraft(mc.screen,"minecraft:stone");
                mc.options.guiScale().set(2);mc.resizeDisplay();stage=36;wait=8;
            } else if(stage==36) {
                checkEditorDraft(mc.screen,"minecraft:stone");capture("03-rule-editor");
                click(mc.screen,"Применить");
                var rules=(List<local.virtualores.OreKind>)field(mc.screen,"rules");
                var rule=rules.stream().filter(r -> r.blockId.equals("minecraft:emerald_block")).findFirst().orElseThrow();
                if(!rule.hostId.equals("minecraft:stone") || Math.abs(rule.chance-.3325)>1e-10 || rule.minY!=-45 || rule.maxY!=-12)
                    throw new AssertionError("Selected host/draft was not applied");
                VirtualOres.LOG.info("UI BLOCK PICKER PASS: ore/host selection, icons, modded registry, localized/ID search, validation, empty results, pagination/wheel, supported group, Escape cancellation, resize, preserved draft and applied host");
                stage=6;wait=20;
            } else if(stage==6 && mc.screen instanceof OreSetupScreen screen) {
                if(!(boolean)field(screen,"enabled"))throw new AssertionError("Default mode unexpectedly disabled during editing");
                var dims=(List<local.virtualores.client.PreviewDimension>)field(screen,"dimensions");
                int custom=java.util.stream.IntStream.range(0,dims.size())
                        .filter(i -> dims.get(i).id().equals("virtualores_test:mines")).findFirst().orElseThrow();
                method(screen,"selectDimension",int.class).invoke(screen,custom);
                var all=(List<local.virtualores.OreKind>)field(screen,"rules");
                int index=java.util.stream.IntStream.range(0,all.size()).filter(i -> all.get(i).dimensionId.equals("virtualores_test:mines")
                        && all.get(i).blockId.equals("virtualores_test:zz_matrix")).findFirst().orElseThrow();
                if(all.get(index).enabled)throw new AssertionError("Modded candidate unexpectedly enabled");
                stage=17;wait=20;
            } else if(stage==17 && mc.screen instanceof OreSetupScreen screen) {
                var current=(local.virtualores.client.PreviewDimension)method(screen,"dimension").invoke(screen);
                if(!current.id().equals("virtualores_test:mines"))throw new AssertionError("Modded screenshot captured wrong dimension");
                var all=(List<local.virtualores.OreKind>)field(screen,"rules");
                int index=java.util.stream.IntStream.range(0,all.size()).filter(i -> all.get(i).dimensionId.equals("virtualores_test:mines")
                        && all.get(i).blockId.equals("virtualores_test:zz_matrix")).findFirst().orElseThrow();
                if(all.get(index).enabled)throw new AssertionError("Trial preview enabled world generation");
                checkModdedPixels(screen,all.get(index));
                capture("10-modded-trial-disabled");
                method(screen,"toggleGeneration",int.class).invoke(screen,index);stage=18;wait=20;
            } else if(stage==18 && mc.screen instanceof OreSetupScreen screen) {
                capture("11-modded-generation-enabled");
                method(screen,"selectDimension",int.class).invoke(screen,0);
                showOnly(screen,"virtualores_test:zinc_ore");stage=19;wait=20;
            } else if(stage==19 && mc.screen instanceof OreSetupScreen screen) {
                checkModdedPixels(screen,((List<local.virtualores.OreKind>)field(screen,"rules")).stream()
                        .filter(r -> r.blockId.equals("virtualores_test:zinc_ore")).findFirst().orElseThrow());
                capture("12-ordinary-zinc-layer");
                showOnly(screen,"virtualores_test:deepslate_zinc_ore");stage=20;wait=20;
            } else if(stage==20 && mc.screen instanceof OreSetupScreen screen) {
                checkModdedPixels(screen,((List<local.virtualores.OreKind>)field(screen,"rules")).stream()
                        .filter(r -> r.blockId.equals("virtualores_test:deepslate_zinc_ore")).findFirst().orElseThrow());
                capture("13-deepslate-zinc-layer");
                var dims=(List<local.virtualores.client.PreviewDimension>)field(screen,"dimensions");
                int nether=java.util.stream.IntStream.range(0,dims.size()).filter(i -> dims.get(i).id().equals("minecraft:the_nether")).findFirst().orElseThrow();
                method(screen,"selectDimension",int.class).invoke(screen,nether);
                showOnly(screen,"virtualores_test:injected_nether_ore");stage=21;wait=20;
            } else if(stage==21 && mc.screen instanceof OreSetupScreen screen) {
                checkModdedPixels(screen,((List<local.virtualores.OreKind>)field(screen,"rules")).stream()
                        .filter(r -> r.blockId.equals("virtualores_test:injected_nether_ore")).findFirst().orElseThrow());
                capture("14-injected-nether-layer");
                method(screen,"selectDimension",int.class).invoke(screen,0);
                method(field(screen,"preview"),"showAll").invoke(field(screen,"preview"));
                // Rebuild visibility button labels as well as the mesh.
                var rebuild=Screen.class.getDeclaredMethod("rebuildWidgets");rebuild.setAccessible(true);rebuild.invoke(screen);
                screen.mouseClicked(450,160,0);screen.mouseDragged(480,170,0,30,10);screen.mouseReleased(480,170,0);
                stage=7;wait=25;
            } else if(stage==7 && mc.screen instanceof OreSetupScreen screen) {
                capture("04-custom-ore-context");click(screen,"Развернуть");stage=13;wait=20;
            } else if(stage==13 && mc.screen instanceof OreSetupScreen screen) {
                checkPreviewPixels(screen);startSelectedPixels(screen,23);
            } else if(stage==22 && mc.screen instanceof OreSetupScreen screen) {
                checkSelectedPixels(screen);
            } else if(stage==23 && mc.screen instanceof OreSetupScreen screen) {
                capture("06-fullscreen-preview");
                screen.mouseClicked(300,150,2);screen.mouseDragged(345,170,2,45,20);screen.mouseReleased(345,170,2);
                stage=14;wait=20;
            } else if(stage==14 && mc.screen instanceof OreSetupScreen screen) {
                capture("07-fullscreen-panned");
                mc.options.guiScale().set(3);mc.resizeDisplay();stage=15;wait=20;
            } else if(stage==15 && mc.screen instanceof OreSetupScreen screen) {
                capture("08-fullscreen-small-gui");
                mc.options.guiScale().set(2);mc.resizeDisplay();
                checkCompactLayout(screen);
                stage=16;wait=20;
            } else if(stage==16 && mc.screen instanceof OreSetupScreen screen) {
                Object preview=field(screen,"preview");
                double panX=(double)field(preview,"panX"),panY=(double)field(preview,"panY");
                screen.keyPressed(256,0,0);
                if((boolean)field(screen,"fullscreen") || (double)field(preview,"panX")!=panX
                        || (double)field(preview,"panY")!=panY)throw new AssertionError("Fullscreen exit lost camera");
                screen.keyPressed(70,0,0);
                if(!(boolean)field(screen,"fullscreen"))throw new AssertionError("F shortcut did not enter fullscreen");
                click(screen,"Назад");
                if((boolean)field(screen,"fullscreen"))throw new AssertionError("Back button failed");
                screen.keyPressed(82,0,0);
                VirtualOres.LOG.info("UI NAVIGATION PASS: fullscreen, four-direction middle pan, capture/release, reset, resize, no table, Escape/F/back, camera preserved");
                click(screen,"Метки:");stage=12;wait=20;
            } else if(stage==12 && mc.screen instanceof OreSetupScreen screen) {
                checkPreviewPixels(screen);startSelectedPixels(screen,24);
            } else if(stage==24 && mc.screen instanceof OreSetupScreen screen) {
                capture("04b-texture-marks");
                checkCompactLayout(screen);
                startHoverCheck(screen);stage=25;wait=8;
            } else if(stage==25 && mc.screen instanceof OreSetupScreen screen) {
                checkHoverFrame(screen,true);capture("15-compact-hover-isolated");
                movePointer(screen,(int)field(screen,"plotX")+10,(int)field(screen,"plotY")+10);stage=26;wait=8;
            } else if(stage==26 && mc.screen instanceof OreSetupScreen screen) {
                checkHoverFrame(screen,false);capture("16-compact-hover-restored");
                mc.options.guiScale().set(3);mc.resizeDisplay();stage=27;wait=12;
            } else if(stage==27 && mc.screen instanceof OreSetupScreen screen) {
                checkCompactLayout(screen);capture("17-compact-small-gui");
                mc.options.guiScale().set(2);mc.resizeDisplay();
                click(screen,"Развернуть");startHoverCheck(screen);stage=28;wait=8;
            } else if(stage==28 && mc.screen instanceof OreSetupScreen screen) {
                checkHoverFrame(screen,true);capture("18-fullscreen-hover-isolated");
                movePointer(screen,(int)field(screen,"plotX")+10,(int)field(screen,"plotY")+10);stage=29;wait=8;
            } else if(stage==29 && mc.screen instanceof OreSetupScreen screen) {
                checkHoverFrame(screen,false);click(screen,"Назад");
                click(screen,"Сохранить");stage=8;wait=20;
            } else if(stage==8 && mc.screen instanceof CreateWorldScreen screen) {
                checkCreationButton(screen);
                if(CreationSetup.profile(screen).geologyVersion()!=2)throw new AssertionError("New world did not select filaments");
                if(!CreationSetup.profile(screen).enabled())throw new AssertionError("Profile not enabled by UI");
                if(CreationSetup.profile(screen).rules().stream().anyMatch(o -> o.blockId.equals("virtualores_test:aa_modifier")))
                    throw new AssertionError("Trial-only candidate leaked into saved generation profile");
                if(CreationSetup.profile(screen).rules().stream().noneMatch(o -> o.blockId.equals("minecraft:emerald_block") && o.minY==-45))
                    throw new AssertionError("Editor changes were not applied");
                click(screen,Component.translatable("selectWorld.create").getString());stage=9;wait=100;
            } else if(stage==9 && mc.level!=null && mc.getSingleplayerServer()!=null) {
                var server=mc.getSingleplayerServer();stage=10;
                server.execute(() -> {
                    try {
                        var runtime=VirtualOres.world(server.overworld());
                        if(runtime!=null && runtime.geology.version()!=2)throw new AssertionError("Runtime did not use filament profile");
                        if(runtime==null || !runtime.settings.enabled())throw new AssertionError("Profile missing before first chunks");
                        if(runtime.settings.profile().rules().stream().noneMatch(o -> o.blockId.equals("minecraft:emerald_block") && o.minY==-45))
                            throw new AssertionError("World profile differs from editor");
                        if(runtime.level.getSeed()!=20261226L)throw new AssertionError("Preview seed mismatch");
                        var terrain=local.virtualores.TerrainSurface.create(runtime.level.getChunkSource().getGenerator(),
                                runtime.level.getChunkSource().randomState(),runtime.level,runtime.level.dimensionType().hasCeiling());
                        for(var ore:runtime.geology.ores())if(expectedDepthSites.containsKey(ore.key())) {
                            var own=new local.virtualores.Geology(runtime.level.getSeed(),List.of(ore),2,terrain)
                                    .sampleLayers(0,-64,0,31,127,31,80);
                            if(!sites(own).toString().equals(expectedDepthSites.get(ore.key())))
                                throw new AssertionError("Created server surface/depth differs from preview: "+ore.id);
                        }
                        VirtualOres.LOG.info("UI SURFACE DEPTH WORLD PASS: creation preview and actual server have identical relative layers for every default ore");
                        var customLevel=server.getLevel(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION,
                                net.minecraft.resources.ResourceLocation.parse("virtualores_test:mines")));
                        var custom=VirtualOres.world(customLevel);
                        if(custom==null || !custom.configured() || custom.geology.ores().size()!=1
                                || !custom.geology.ores().getFirst().blockId.equals("virtualores_test:zz_matrix")
                                || custom.settings!=runtime.settings)throw new AssertionError("Custom dimension profile missing on real server");
                        var position=new net.minecraft.core.BlockPos(2048,40,2048);
                        var chunk=customLevel.getChunkAt(position);
                        if(!chunk.hasData(VirtualOres.LEDGER) || !chunk.getData(VirtualOres.LEDGER).pending)
                            throw new AssertionError("Custom dimension new chunks not initialized through real event");
                        for(int i=0;i<32 && custom.ledger(chunk)==null;i++)custom.tick();
                        if(custom.ledger(chunk)==null)throw new AssertionError("Custom dimension pending chunk did not finalize");
                        if(VirtualOres.enabled(server.getLevel(net.minecraft.world.level.Level.NETHER)))
                            throw new AssertionError("Unconfigured Nether activated implicitly");
                        VirtualOres.LOG.info("UI DIMENSION WORLD PASS: custom rule saved before generation, isolated runtime, shared settings, actual new chunk pending/finalization, unconfigured Nether untouched");
                        VirtualOres.LOG.info("UI SMOKE PASS: UI editing, real world creation, saved profile, enabled at first chunks, matching seed");
                    } catch(Throwable e) {VirtualOres.LOG.error("UI SMOKE FAILED",e);}
                    mc.execute(mc::stop);
                });
            }
        } catch(Throwable e){VirtualOres.LOG.error("UI SMOKE FAILED at stage "+stage,e);mc.stop();}
    }
}
