package local.virtualores.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

final class AddOreScreen extends Screen {
    private final OreSetupScreen parent;
    private EditBox id;
    private String error="";
    AddOreScreen(OreSetupScreen parent) { super(Component.literal("Добавить руду по ID"));this.parent=parent; }
    @Override protected void init() {
        String previous=id==null?"":id.getValue();
        int total=Math.min(420,width-24),left=(width-total)/2;
        id=addRenderableWidget(new EditBox(font,left,80,total-86,20,Component.literal("ID рудного блока")));
        id.setMaxLength(256);id.setValue(previous);setInitialFocus(id);
        addRenderableWidget(new CompactButton("Выбрать…",left+total-78,80,78,18,() ->
                minecraft.setScreen(new BlockPickerScreen(this,"Выбор рудного блока",id.getValue(),false,
                        value -> id.setValue(value)))));
        addRenderableWidget(new CompactButton("Добавить",width/2+5,115,110,18,() -> {
            try {parent.addRule(id.getValue().trim());minecraft.setScreen(parent);}
            catch(RuntimeException e){error=e.getMessage();}
        }).primary());
        addRenderableWidget(new CompactButton("Отмена",width/2-115,115,110,18,this::onClose));
    }
    @Override public void onClose(){minecraft.setScreen(parent);}
    @Override public void renderBackground(GuiGraphics g,int mx,int my,float delta) {}
    @Override public void render(GuiGraphics g,int mx,int my,float delta){
        g.fill(0,0,width,height,CompactButton.BACKGROUND);g.drawCenteredString(font,title,width/2,25,0xffe8eff4);
        g.drawCenteredString(font,"Полный ID блока, например mod:tin_ore",width/2,60,0xffb3c2cd);
        g.drawCenteredString(font,font.plainSubstrByWidth(error,width-20),width/2,150,0xffe8eff4);
        g.drawCenteredString(font,"Генератор может быть нестандартным. Нужна проверка в мире.",width/2,175,0xffb3c2cd);
        super.render(g,mx,my,delta);
    }
}
