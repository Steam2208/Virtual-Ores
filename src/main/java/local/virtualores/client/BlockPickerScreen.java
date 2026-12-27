package local.virtualores.client;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import local.virtualores.OreBlocks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;

/** Search the same block registry and validation rules that the saved profile uses. */
final class BlockPickerScreen extends Screen {
    private record Choice(String id,String label,ItemStack icon) {}
    private static final int ROW_HEIGHT=28,ROWS_Y=76;
    private final Screen parent;
    private final Consumer<String> selected;
    private final String current;
    private final List<Choice> choices;
    private final List<Button> rows=new ArrayList<>();
    private List<Choice> matches=List.of();
    private EditBox search;
    private CompactButton previous,next;
    private String query="";
    private int page,pageSize,left,listWidth;

    BlockPickerScreen(Screen parent,String title,String current,boolean hostGroup,Consumer<String> selected) {
        super(Component.literal(title));this.parent=parent;this.current=current;this.selected=selected;
        List<Choice> entries=new ArrayList<>();
        for(var block:BuiltInRegistries.BLOCK) {
            String id=BuiltInRegistries.BLOCK.getKey(block).toString();
            try { OreBlocks.requireBlock(id); }
            catch(IllegalArgumentException ignored) { continue; }
            entries.add(new Choice(id,block.getName().getString(),new ItemStack(block.asItem())));
        }
        entries.sort(Comparator.comparing((Choice c) -> c.label.toLowerCase(Locale.ROOT)).thenComparing(Choice::id));
        if(hostGroup) {
            entries.addFirst(new Choice("#minecraft:base_stone_nether",
                    "Каменные породы Незера",new ItemStack(Blocks.NETHERRACK)));
            entries.addFirst(new Choice("#minecraft:base_stone_overworld",
                    "Каменные породы Верхнего мира",new ItemStack(Blocks.STONE)));
            if(current.contains(","))entries.addFirst(new Choice(current,
                    "Найденные блоки появления (набор)",new ItemStack(Blocks.STONE)));
        }
        choices=List.copyOf(entries);
    }
    @Override protected void init() {
        listWidth=Math.min(560,width-24);left=(width-listWidth)/2;
        pageSize=Math.max(1,(height-ROWS_Y-44)/ROW_HEIGHT);
        rows.clear();
        search=addRenderableWidget(new EditBox(font,left,36,listWidth,18,Component.literal("Поиск по названию или ID блока")));
        search.setMaxLength(256);search.setValue(query);
        search.setHint(Component.literal("Название или mod:block"));
        search.setResponder(value -> { query=value;page=0;filter(); });
        previous=addRenderableWidget(new CompactButton("‹",width/2-64,height-28,22,18,() -> changePage(-1)));
        next=addRenderableWidget(new CompactButton("›",width/2+42,height-28,22,18,() -> changePage(1)));
        addRenderableWidget(new CompactButton("Назад",left,height-28,Math.min(84,listWidth/4),18,this::onClose));
        filter();setInitialFocus(search);
    }
    private void filter() {
        String needle=query.strip().toLowerCase(Locale.ROOT);
        matches=choices.stream().filter(c -> c.id.toLowerCase(Locale.ROOT).contains(needle)
                || c.label.toLowerCase(Locale.ROOT).contains(needle)).toList();
        page=Math.max(0,Math.min(page,pageCount()-1));
        refreshRows();
    }
    private int pageCount() { return Math.max(1,(matches.size()+pageSize-1)/pageSize); }
    private void changePage(int delta) {
        int wanted=Math.max(0,Math.min(page+delta,pageCount()-1));
        if(wanted!=page){page=wanted;refreshRows();}
    }
    private void refreshRows() {
        for(Button row:rows)removeWidget(row);
        rows.clear();
        for(int i=page*pageSize;i<Math.min(matches.size(),(page+1)*pageSize);i++) {
            Choice choice=matches.get(i);
            Button row=new BlockButton(choice,left,ROWS_Y+(i-page*pageSize)*ROW_HEIGHT,listWidth,
                    choice.id.equals(current),() -> {
                        selected.accept(choice.id);minecraft.setScreen(parent);
                    });
            row.setTooltip(Tooltip.create(Component.literal(choice.label+"\n"+choice.id
                    +(choice.id.startsWith("#")?"\nГруппа блоков":"")+"\nНажмите, чтобы выбрать")));
            rows.add(addRenderableWidget(row));
        }
        previous.active=page>0;next.active=page+1<pageCount();
    }
    @Override public boolean mouseScrolled(double x,double y,double horizontal,double vertical) {
        if(x>=left && x<left+listWidth && y>=ROWS_Y && y<height-36 && vertical!=0) {
            changePage(vertical>0?-1:1);return true;
        }
        return super.mouseScrolled(x,y,horizontal,vertical);
    }
    @Override public void onClose() { minecraft.setScreen(parent); }
    @Override public void renderBackground(GuiGraphics g,int mx,int my,float delta) {}
    @Override public void render(GuiGraphics g,int mx,int my,float delta) {
        g.fill(0,0,width,height,CompactButton.BACKGROUND);
        g.drawCenteredString(font,font.plainSubstrByWidth(title.getString(),width-24),width/2,12,CompactButton.INK);
        g.drawString(font,"Найдено: "+matches.size(),left,61,CompactButton.MUTED,false);
        if(matches.isEmpty())g.drawCenteredString(font,"Блоки не найдены. Измените поиск.",width/2,ROWS_Y+18,CompactButton.MUTED);
        g.drawCenteredString(font,(page+1)+" / "+pageCount(),width/2,height-23,CompactButton.MUTED);
        super.render(g,mx,my,delta);
    }
    private static final class BlockButton extends Button {
        private final Choice choice;
        private final boolean selected;
        BlockButton(Choice choice,int x,int y,int width,boolean selected,Runnable action) {
            super(x,y,width,ROW_HEIGHT-2,Component.literal(choice.label+" · "+choice.id),b -> action.run(),DEFAULT_NARRATION);
            this.choice=choice;this.selected=selected;
        }
        @Override protected void renderWidget(GuiGraphics g,int mx,int my,float delta) {
            int x=getX(),y=getY(),w=getWidth();
            g.fill(x,y,x+w,y+getHeight(),isHoveredOrFocused()?0xff263b49:selected?0xff223b49:CompactButton.PANEL);
            if(selected)g.fill(x,y,x+2,y+getHeight(),0xff90b8ca);
            if(isFocused())g.renderOutline(x,y,w,getHeight(),CompactButton.INK);
            if(!choice.icon.isEmpty())g.renderItem(choice.icon,x+5,y+5);
            else g.renderOutline(x+7,y+7,12,12,CompactButton.MUTED);
            var font=Minecraft.getInstance().font;
            g.drawString(font,font.plainSubstrByWidth(choice.label,w-34),x+28,y+3,CompactButton.INK,false);
            g.drawString(font,font.plainSubstrByWidth(choice.id,w-34),x+28,y+14,CompactButton.MUTED,false);
        }
    }
}
