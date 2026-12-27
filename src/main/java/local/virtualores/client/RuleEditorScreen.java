package local.virtualores.client;

import java.util.Locale;
import local.virtualores.OreBlocks;
import local.virtualores.OreKind;
import local.virtualores.OreProfile;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

final class RuleEditorScreen extends Screen {
    private final OreSetupScreen parent;
    private final OreKind original;
    private boolean active,relative;
    private String dimension;
    private EditBox lo,hi,chance,minRadius,maxRadius,host;
    private String error="";
    private int left,top,column;
    RuleEditorScreen(OreSetupScreen parent,OreKind ore) {
        super(Component.literal(ore.label));this.parent=parent;original=ore;active=ore.enabled;dimension=ore.dimensionId;relative=ore.surfaceRelative;
    }
    private EditBox field(int x,int y,int w,String name,String value) {
        EditBox box=new EditBox(font,x,y,w,18,Component.literal(name));
        box.setMaxLength(Math.max(256,value.length()));box.setValue(value);addRenderableWidget(box);return box;
    }
    private static String depthNumber(double n) { return java.math.BigDecimal.valueOf(n).stripTrailingZeros().toPlainString(); }
    private static String number(double n) { return String.format(Locale.ROOT,"%.2f",n); }
    @Override protected void init() {
        // Preserve unsaved text when the game window is resized.
        String oldLo=lo==null?(relative?depthNumber(original.minDepth):Integer.toString(original.minY)):lo.getValue();
        String oldHi=hi==null?(relative?depthNumber(original.maxDepth):Integer.toString(original.maxY)):hi.getValue();
        String oldChance=chance==null?number(original.chance*100):chance.getValue();
        String oldMin=minRadius==null?number(original.minRadius):minRadius.getValue();
        String oldMax=maxRadius==null?number(original.maxRadius):maxRadius.getValue();
        String oldHost=host==null?original.hostId:host.getValue();
        int total=Math.min(420,width-24);left=(width-total)/2;column=(total-12)/2;top=104;
        addRenderableWidget(new CompactButton("Измерение: "+PreviewDimension.label(dimension),left,55,total,18,() -> {
            var choices=parent.dimensions();int index=0;
            for(int i=0;i<choices.size();i++)if(choices.get(i).id().equals(dimension)){index=i+1;break;}
            dimension=choices.get(index%choices.size()).id();
            rebuildWidgets();
        }));
        var mode=new CompactButton(relative?"Высота: глубина от поверхности, %":"Высота: абсолютный Y",left,77,total,18,this::toggleHeight);
        mode.active=parent.supportsDepth();
        mode.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(
                "0% — природная поверхность, 100% — дно измерения. В Незере — верхний пол под потолком. Рельеф до построек и добычи. Перевод Y/процентов — по X=0, Z=0.")));
        addRenderableWidget(mode);
        lo=field(left,top+10,column,relative?"От глубины, %":"Минимум Y",oldLo);
        hi=field(left+column+12,top+10,column,relative?"До глубины, %":"Максимум Y",oldHi);
        chance=field(left,top+44,column,"Шанс точки на нити, %",oldChance);
        minRadius=field(left+column+12,top+44,column,"Минимальная толщина нити",oldMin);
        maxRadius=field(left,top+78,column,"Максимальная толщина нити",oldMax);
        addRenderableWidget(new CompactButton(active?"Руда: включена":"Руда: выключена",left+column+12,top+78,column,18,() -> {
            active=!active;rebuildWidgets();
        }).selected(() -> active));
        host=field(left,top+112,total-86,"В каком блоке появляется",oldHost);
        addRenderableWidget(new CompactButton("Выбрать…",left+total-78,top+112,78,18,() ->
                minecraft.setScreen(new BlockPickerScreen(this,"В каком блоке появляется",host.getValue(),true,
                        value -> host.setValue(value)))));
        addRenderableWidget(new CompactButton("Применить",width/2+5,height-27,105,18,this::apply).primary());
        addRenderableWidget(new CompactButton("Отмена",width/2-110,height-27,105,18,this::onClose));
    }
    private void toggleHeight() {
        try {
            var d=parent.dimensions().stream().filter(x -> x.id().equals(dimension)).findFirst().orElseThrow();
            var depth=parent.depthFor(dimension,parent.previewSeed());
            int surface=depth.surfaceY(0,0);
            if(surface<=d.minY()) {
                relative=!relative;
                lo.setValue(relative?depthNumber(original.minDepth):Integer.toString(Math.max(d.minY(),Math.min(d.maxY(),original.minY))));
                hi.setValue(relative?depthNumber(original.maxDepth):Integer.toString(Math.max(d.minY(),Math.min(d.maxY(),original.maxY))));
                error="В X=0, Z=0 нет поверхности: подставлены исходные значения режима.";
                rebuildWidgets();return;
            }
            if(relative) {
                original.withDepth(decimal(lo),decimal(hi)); // Validate before converting editable text.
                int lower=depth.atDepth(surface,decimal(hi)),upper=depth.atDepth(surface,decimal(lo));
                lo.setValue(Integer.toString(lower));hi.setValue(Integer.toString(upper));
            } else {
                if(Integer.parseInt(lo.getValue())>Integer.parseInt(hi.getValue()))throw new IllegalArgumentException("Inverted Y range");
                double near=local.virtualores.DepthHeight.percent(Integer.parseInt(hi.getValue()),surface,d.minY());
                double far=local.virtualores.DepthHeight.percent(Integer.parseInt(lo.getValue()),surface,d.minY());
                lo.setValue(depthNumber(near));hi.setValue(depthNumber(far));
            }
            relative=!relative;error="";rebuildWidgets();
        } catch(RuntimeException e) { error="Не удалось перевести диапазон: проверьте числа и рельеф X=0, Z=0."; }
    }
    private static double decimal(EditBox box) { return Double.parseDouble(box.getValue().replace(',','.')); }
    private void apply() {
        try {
            OreKind next=original.configured(active,relative?original.minY:Integer.parseInt(lo.getValue()),relative?original.maxY:Integer.parseInt(hi.getValue()),
                    decimal(chance)/100,decimal(minRadius),decimal(maxRadius),host.getValue().trim()).inDimension(dimension);
            next=relative?next.withDepth(decimal(lo),decimal(hi)):next.absoluteHeight();
            new OreBlocks.Palette(new OreProfile(false,java.util.List.of(next.configured(true,next.minY,next.maxY,
                    next.chance,next.minRadius,next.maxRadius,next.hostId))));
            if(dimension.equals(OreKind.UNASSIGNED))throw new IllegalArgumentException("Выберите измерение");
            parent.updateRule(original,next);minecraft.setScreen(parent);
        } catch(RuntimeException e) { error=relative?"Глубина: 0 ≤ от ≤ до ≤ 100; проверьте шанс, толщину и блок.":"Проверьте Y, шанс 0–100%, толщину 0.5–12 и блок."; }
    }
    @Override public void onClose() { minecraft.setScreen(parent); }
    @Override public void renderBackground(GuiGraphics g,int mx,int my,float delta) {}
    @Override public void render(GuiGraphics g,int mx,int my,float delta) {
        g.fill(0,0,width,height,CompactButton.BACKGROUND);
        g.drawCenteredString(font,title,width/2,12,0xffe8eff4);
        g.drawCenteredString(font,font.plainSubstrByWidth(original.blockId,width-20),width/2,27,0xffb3c2cd);
        g.drawCenteredString(font,font.plainSubstrByWidth(error.isEmpty()?parent.compatibility(original):error,width-20),width/2,42,0xffe8eff4);
        String[] labels={relative?"От глубины, %":"Минимум Y",relative?"До глубины, %":"Максимум Y","Шанс точки на нити, %","Толщина от, блоки","Толщина до, блоки"};
        int[] xs={left,left+column+12,left,left+column+12,left};
        int[] ys={top,top,top+34,top+34,top+68};
        for(int i=0;i<labels.length;i++)g.drawString(font,labels[i],xs[i],ys[i],0xffb3c2cd,false);
        g.drawString(font,"В каком блоке появляется",left,top+102,0xffb3c2cd,false);
        super.render(g,mx,my,delta);
    }
}
