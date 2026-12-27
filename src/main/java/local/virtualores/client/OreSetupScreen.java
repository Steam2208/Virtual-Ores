package local.virtualores.client;

import java.util.ArrayList;
import java.util.List;
import local.virtualores.OreBlocks;
import local.virtualores.OreKind;
import local.virtualores.OreProfile;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.network.chat.Component;

public final class OreSetupScreen extends Screen {
    private final CreateWorldScreen parent;
    private final List<OreKind> rules;
    private final List<OreCatalog.Entry> catalog;
    private final long seed;
    private final int geologyVersion;
    private final List<PreviewDimension> dimensions;
    private final net.minecraft.core.Registry<net.minecraft.world.level.dimension.LevelStem> stems;
    private final net.minecraft.core.RegistryAccess registries;
    private final java.util.Set<String> retained=new java.util.HashSet<>();
    private List<Integer> visibleIndices=List.of();
    private int dimension;
    private final GeologyPreview preview = new GeologyPreview();
    private boolean enabled, fullscreen;
    private int dragButton=-1;
    private int selected, page, pageSize, listWidth, plotX, plotY, plotWidth, plotHeight;
    private record OreRow(Button button,int index) {}
    private final List<OreRow> oreRows=new ArrayList<>();
    private static final int ROW_Y=56,ROW_HEIGHT=18;
    private String error = "";

    public OreSetupScreen(CreateWorldScreen parent) {
        super(Component.literal("Виртуальные руды")); this.parent = parent;
        OreProfile saved = CreationSetup.profile(parent);
        rules = new ArrayList<>(saved.rules()); enabled = saved.enabled(); geologyVersion=saved.geologyVersion();
        rules.forEach(r -> retained.add(r.key()));
        var context=parent.getUiState().getSettings();
        stems=context.selectedDimensions().bake(context.datapackDimensions()).dimensions();
        registries=context.worldgenLoadContext();
        dimensions=PreviewDimension.discover(stems);
        catalog = OreCatalog.discover(context.worldgenLoadContext(),stems);
        seed = parent.getUiState().getSettings().options().seed();
        for (OreCatalog.Entry entry : catalog) {
            var scopes=entry.dimensions().isEmpty()?java.util.Set.of(OreKind.UNASSIGNED):entry.dimensions();
            for(String scope:scopes.stream().sorted().toList()) {
                if(rules.stream().anyMatch(r -> r.dimensionId.equals(scope)
                        && (r.blockId.equals(entry.id()) || r.deepBlockId.equals(entry.id()))))continue;
                OreKind r=OreKind.custom(entry.id(),entry.label()).inDimension(scope);
                PreviewDimension d=dimensions.stream().filter(x -> x.id().equals(scope)).findFirst().orElse(dimensions.getFirst());
                int lo=Math.max(d.minY(),scope.equals(OreKind.OVERWORLD)?r.minY:0);
                int hi=Math.min(d.maxY(),scope.equals(OreKind.OVERWORLD)?r.maxY:Math.min(128,d.maxY()));
                if(lo>hi){lo=d.minY();hi=d.maxY();}
                OreKind candidate=r.configured(false,lo,hi,r.chance,r.minRadius,r.maxRadius,entry.host(scope));
                if(geologyVersion==2)candidate=candidate.withDepth(0,scope.equals(OreKind.OVERWORLD)?96.875:100);
                rules.add(candidate);
            }
        }
    }
    boolean supportsDepth() { return geologyVersion==2; }
    long previewSeed() { return seed; }
    private PreviewDimension dimension() { return dimensions.get(dimension); }
    List<PreviewDimension> dimensions() { return dimensions.stream().filter(d -> !d.id().equals(OreKind.UNASSIGNED)).toList(); }
    private void selectDimension(int next) {
        dimension=Math.floorMod(next,dimensions.size());page=0;
        for(int i=0;i<rules.size();i++)if(rules.get(i).dimensionId.equals(dimension().id())){selected=i;break;}
        rebuildWidgets();
    }
    private List<OreKind> dimensionRules() { return visibleIndices.stream().map(rules::get).toList(); }
    private void dimensionButton(int x,int y,int w) {
        button("‹",x,y,16,() -> selectDimension(dimension-1));
        button("›",x+w-16,y,16,() -> selectDimension(dimension+1));
        Button b=button(dimension().label(),x+19,y,w-38,() -> selectDimension(dimension+1));
        tooltip(b,"Измерение: "+dimension().id()+" · Y "+dimension().minY()+"…"+dimension().maxY()+". Нажмите для переключения.");
    }
    private OreKind selected() { return visibleIndices.contains(selected) ? rules.get(selected) : null; }
    private CompactButton button(String label,int x,int y,int w,Runnable action) {
        return addRenderableWidget(new CompactButton(label,x,y,w,16,action));
    }
    private static void tooltip(Button b,String text) {
        b.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(text)));
    }
    private void filters(int x,int y) {
        button("Все",x,y,28,() -> {preview.showAll(dimensionRules());rebuildWidgets();});
        button("Скрыть",x+31,y,43,() -> {preview.hideAll(dimensionRules());rebuildWidgets();});
    }
    @Override protected void init() {
        dragButton=-1;oreRows.clear();preview.isolate(null);
        visibleIndices=java.util.stream.IntStream.range(0,rules.size())
                .filter(i -> rules.get(i).dimensionId.equals(dimension().id())).boxed().toList();
        if(fullscreen) { initFullscreen();rebuildPoints();return; }
        listWidth=Math.max(126,Math.min(184,width*27/100));
        plotX=listWidth+8;plotY=56;plotWidth=width-plotX-8;plotHeight=Math.max(40,height-plotY-24);
        pageSize=Math.max(1,(height-ROW_Y-78)/ROW_HEIGHT);
        page=Math.min(page,Math.max(0,(visibleIndices.size()-1)/pageSize));
        filters(listWidth-78,34);
        dimensionButton(plotX,34,plotWidth);
        for(int row=0;row<pageSize;row++) {
            int at=page*pageSize+row;if(at>=visibleIndices.size())break;
            int index=visibleIndices.get(at);OreKind ore=rules.get(index);int yy=ROW_Y+row*ROW_HEIGHT;
            Button generation=button(ore.enabled?"−":"+",8,yy,16,() -> toggleGeneration(index)).selected(() -> rules.get(index).enabled);
            tooltip(generation,(ore.enabled?"Выключить":"Включить")+" генерацию: "+ore.label+" · "+ore.blockId);
            CompactButton selection=button(preview.key(ore)+(ore.enabled?" ":"* ")+ore.label,26,yy,listWidth-50,
                    () -> {selected=index;}).swatch(preview.color(ore)).selected(() -> selected==index);
            oreRows.add(new OreRow(selection,index));
            tooltip(selection,ore.label+" · "+ore.blockId+"\nНаведение: только эта руда. Нажатие: выбрать для параметров."
                    +(ore.enabled?"":"\n* Пробный слой; генерация выключена."));
            Button visibility=button(preview.visible(ore)?"Да":"Нет",listWidth-22,yy,18,() -> {
                preview.toggle(ore);rebuildWidgets();
            }).eye().selected(() -> preview.visible(ore));
            tooltip(visibility,"Показать / скрыть слой: "+ore.label+". Генерация не меняется.");
        }
        button("‹",8,height-73,18,() -> changePage(-1));
        button("›",listWidth-22,height-73,18,() -> changePage(1));
        int half=(listWidth-20)/2;
        Button edit=button("Параметры…",8,height-51,half,() -> {
            if(selected()!=null)minecraft.setScreen(new RuleEditorScreen(this,selected()));
        });
        edit.active=selected()!=null;
        button("Добавить ID…",12+half,height-51,half,() -> minecraft.setScreen(new AddOreScreen(this)));
        button(enabled?"Режим: включён":"Режим: выключен",8,height-29,listWidth-12,() -> {
            enabled=!enabled;rebuildWidgets();
        }).selected(() -> enabled);
        int controlX=width-210;
        button(preview.shapes?"Метки: да":"Метки: нет",controlX,8,65,() -> {preview.shapes=!preview.shapes;rebuildWidgets();}).selected(() -> preview.shapes);
        button("Сброс",controlX+69,8,44,preview::resetView);
        button("Развернуть",controlX+117,8,85,this::toggleFullscreen);
        // Draft actions stay in the bottom status bar, outside the camera's input region.
        button("Отмена",width-136,height-20,58,this::onClose);
        button("Сохранить",width-74,height-20,66,this::save).primary();
        rebuildPoints();
    }
    private void changePage(int delta) {
        int next=Math.max(0,Math.min(page+delta,Math.max(0,(visibleIndices.size()-1)/pageSize)));
        if(next!=page){page=next;rebuildWidgets();}
    }
    private void toggleFullscreen() { fullscreen=!fullscreen;rebuildWidgets(); }
    private void initFullscreen() {
        plotX=8;plotY=32;plotWidth=width-16;plotHeight=Math.max(40,height-plotY-46);
        button("Назад",8,8,42,this::toggleFullscreen);
        int dw=Math.max(50,width-261);
        dimensionButton(55,8,dw);
        int x=55+dw+5;
        filters(x,8);
        button(preview.shapes?"Метки: да":"Метки: нет",x+79,8,65,() -> {preview.shapes=!preview.shapes;rebuildWidgets();}).selected(() -> preview.shapes);
        button("Сброс",x+149,8,44,preview::resetView);
        pageSize=Math.max(1,(width-60)/100);
        page=Math.min(page,Math.max(0,(visibleIndices.size()-1)/pageSize));
        int legendW=Math.max(1,(width-60)/pageSize),legendY=height-38;
        button("‹",8,legendY,18,() -> changePage(-1));
        button("›",width-26,legendY,18,() -> changePage(1));
        for(int row=0;row<pageSize;row++) {
            int at=page*pageSize+row;if(at>=visibleIndices.size())break;int index=visibleIndices.get(at);
            OreKind ore=rules.get(index);
            CompactButton chip=button(preview.key(ore)+(ore.enabled?" ":"* ")+ore.label,30+row*legendW,legendY,legendW-4,() -> {
                selected=index;preview.toggle(ore);rebuildWidgets();
            }).swatch(preview.color(ore)).selected(() -> preview.visible(ore));
            oreRows.add(new OreRow(chip,index));
            tooltip(chip,ore.label+" · "+ore.blockId+"\nНаведение: изолировать; нажатие: показать / скрыть."
                    +(ore.enabled?"":"\n* Генерация выключена."));
        }
    }
    local.virtualores.DepthHeight depthFor(String dimension,long seed) {
        // World-creation-scoped cache is bounded and survives closing/reopening this screen.
        var stem=stems.get(net.minecraft.resources.ResourceLocation.parse(dimension));
        return stem==null?null:CreationSetup.terrain(parent,stem,registries,seed);
    }
    private void rebuildPoints() {
        preview.rebuild(seed,dimensionRules(),geologyVersion,dimension().id(),dimension().minY(),dimension().maxY(),
                depthFor(dimension().id(),seed));
    }
    private void toggleGeneration(int index) {
        OreKind ore=rules.get(index);
        if(ore.dimensionId.equals(OreKind.UNASSIGNED)) { error="Сначала выберите измерение в параметрах руды.";return; }
        if(!ore.enabled && (ore.hostId.isBlank() || ore.hostId.equals("?"))) { selected=index;minecraft.setScreen(new RuleEditorScreen(this,ore));return; }
        updateRule(ore,ore.configured(!ore.enabled,ore.minY,ore.maxY,ore.chance,ore.minRadius,ore.maxRadius,ore.hostId));
        error="";rebuildWidgets();
    }
    void updateRule(OreKind old,OreKind changed) {
        int index=rules.indexOf(old);
        if(index>=0) {
            for(int i=rules.size()-1;i>=0;i--) {
                OreKind other=rules.get(i);
                if(other==old || !other.dimensionId.equals(changed.dimensionId))continue;
                boolean duplicate=other.id.equals(changed.id) || other.blockId.equals(changed.blockId)
                        || other.deepBlockId.equals(changed.deepBlockId);
                if(!duplicate)continue;
                if(other.enabled || retained.contains(other.key()))
                    throw new IllegalArgumentException("Руда уже настроена в этом измерении");
                rules.remove(i);if(i<index)index--;
            }
            rules.set(index,changed);retained.remove(old.key());retained.add(changed.key());
            for(int i=0;i<dimensions.size();i++)if(dimensions.get(i).id().equals(changed.dimensionId)){dimension=i;break;}
            selected=index;
        }
    }
    void addRule(String id) {
        var block=OreBlocks.requireBlock(id);
        String canonical=net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(block).toString();
        if(rules.stream().anyMatch(r -> r.dimensionId.equals(dimension().id()) && (r.blockId.equals(canonical)||r.deepBlockId.equals(canonical))))
            throw new IllegalArgumentException("Этот блок уже есть в списке");
        OreKind ore=OreKind.custom(canonical,block.getName().getString()).inDimension(dimension().id());
        String host=switch(dimension().id()) {
            case "minecraft:the_nether" -> "minecraft:netherrack";
            case "minecraft:the_end" -> "minecraft:end_stone";
            default -> "#minecraft:base_stone_overworld";
        };
        int lo=Math.max(dimension().minY(),ore.minY),hi=Math.min(dimension().maxY(),ore.maxY);
        if(lo>hi){lo=dimension().minY();hi=dimension().maxY();}
        ore=ore.configured(!dimension().id().equals(OreKind.UNASSIGNED),lo,hi,ore.chance,ore.minRadius,ore.maxRadius,host);
        if(geologyVersion==2)ore=ore.withDepth(0,dimension().id().equals(OreKind.OVERWORLD)?96.875:100);
        retained.add(ore.key());
        rules.add(ore); selected=rules.size()-1; page=((int)rules.stream().filter(r -> r.dimensionId.equals(dimension().id())).count()-1)/Math.max(1,pageSize);
    }
    String compatibility(OreKind ore) {
        return catalog.stream().anyMatch(e -> (e.id().equals(ore.blockId)||e.id().equals(ore.deepBlockId)) && e.standard())
                ? "Найден стандартный OreFeature" : "Генератор неизвестен; проверьте в мире";
    }
    private void save() {
        try {
            OreProfile profile=new OreProfile(enabled,rules.stream().filter(r -> r.enabled || retained.contains(r.key())).toList(),geologyVersion);
            for(PreviewDimension d:dimensions())new OreBlocks.Palette(new OreProfile(false,profile.rulesFor(d.id()),geologyVersion));
            CreationSetup.save(parent,profile); minecraft.setScreen(parent);
        } catch(RuntimeException e) { error=e.getMessage(); }
    }
    @Override public void removed() {
        preview.release();
        super.removed();
    }
    @Override public void onClose() {
        if(fullscreen) { toggleFullscreen();return; }
        minecraft.setScreen(parent);
    }
    // Screen.render calls renderBackground before widgets; our opaque panel is the background.
    @Override public void renderBackground(GuiGraphics g,int mx,int my,float delta) {}
    @Override public void render(GuiGraphics g,int mx,int my,float delta) {
        g.fill(0,0,width,height,CompactButton.BACKGROUND);
        OreKind isolated=null;
        for(OreRow row:oreRows)if(row.button.isMouseOver(mx,my)){isolated=rules.get(row.index);break;}
        preview.isolate(isolated==null?null:isolated.key());
        if(!fullscreen) {
            g.fill(0,29,listWidth,height,CompactButton.PANEL);
            g.fill(listWidth,29,listWidth+1,height,0xff2b3d48);
            g.drawString(font,font.plainSubstrByWidth(title.getString(),Math.max(1,width-230)),10,12,CompactButton.INK,false);
            g.drawString(font,font.plainSubstrByWidth("Руды · "+visibleIndices.size(),listWidth-90),8,38,CompactButton.MUTED,false);
            String pages=(page+1)+" / "+Math.max(1,(visibleIndices.size()+pageSize-1)/pageSize);
            g.drawString(font,pages,Math.max(30,(listWidth-font.width(pages))/2),height-69,CompactButton.MUTED,false);
        }
        preview.render(g,font,plotX,plotY,plotWidth,plotHeight,isolated==null?selected():isolated,mx,my);
        String hint=error.isEmpty()?(fullscreen?"ЛКМ: поворот · СКМ: сдвиг · колесо: масштаб · Esc: назад":
                "ЛКМ: поворот · СКМ: сдвиг · колесо: масштаб"):error;
        int hintWidth=fullscreen?width-16:plotWidth-144;
        if(hintWidth>36)g.drawString(font,font.plainSubstrByWidth(hint,hintWidth),fullscreen?8:plotX,height-13,CompactButton.MUTED,false);
        super.render(g,mx,my,delta);
    }
    private boolean overPlot(double x,double y) {
        return x>=plotX && x<plotX+plotWidth && y>=plotY && y<plotY+plotHeight;
    }
    @Override public boolean mouseClicked(double x,double y,int button) {
        if((button==0 || button==2) && overPlot(x,y)) {
            dragButton=button;setDragging(true);return true;
        }
        return super.mouseClicked(x,y,button);
    }
    @Override public boolean mouseReleased(double x,double y,int button) {
        if(button==dragButton) { dragButton=-1;setDragging(false);return true; }
        return super.mouseReleased(x,y,button);
    }
    @Override public boolean mouseDragged(double x,double y,int button,double dx,double dy) {
        // Capture only a drag begun on the plot, and keep it when the pointer leaves its bounds.
        if(button==dragButton) {
            if(button==2)preview.pan(dx,dy);
            else preview.drag(dx,dy);
            return true;
        }
        return super.mouseDragged(x,y,button,dx,dy);
    }
    @Override public boolean keyPressed(int key,int scan,int modifiers) {
        switch(key) {
            case 70 -> toggleFullscreen();
            case 82 -> preview.resetView();
            case 65 -> preview.yaw+=.12;
            case 68 -> preview.yaw-=.12;
            case 87 -> preview.pitch=Math.min(1.2,preview.pitch+.1);
            case 83 -> preview.pitch=Math.max(-1.2,preview.pitch-.1);
            default -> { return super.keyPressed(key,scan,modifiers); }
        }
        return true;
    }
    @Override public boolean mouseScrolled(double x,double y,double horizontal,double vertical) {
        if(x>=plotX && y>=plotY && x<plotX+plotWidth && y<plotY+plotHeight) {
            preview.zoom=Math.max(.5,Math.min(4,preview.zoom+vertical*.1));
            return true;
        }
        if(!fullscreen && x>=0 && x<listWidth && y>=ROW_Y && y<height-76 && vertical!=0) {
            changePage(vertical>0?-1:1);return true;
        }
        return super.mouseScrolled(x,y,horizontal,vertical);
    }
}
