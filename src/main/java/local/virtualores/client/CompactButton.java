package local.virtualores.client;

import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/** Flat, compact controls; retains vanilla focus, narration, tooltips and input handling. */
final class CompactButton extends Button {
    static final int BACKGROUND=0xff111c24, PANEL=0xff172630, INK=0xffe8eff4, MUTED=0xff9cadb9;
    private BooleanSupplier selected=() -> false;
    private boolean primary,eye;
    private int swatch;

    CompactButton(String label,int x,int y,int w,int h,Runnable action) {
        super(x,y,w,h,Component.literal(label),b -> action.run(),DEFAULT_NARRATION);
    }
    CompactButton selected(BooleanSupplier value) { selected=value;return this; }
    CompactButton primary() { primary=true;return this; }
    CompactButton eye() { eye=true;return this; }
    CompactButton swatch(int color) { swatch=color;return this; }

    @Override protected void renderWidget(GuiGraphics g,int mx,int my,float delta) {
        int x=getX(),y=getY(),w=getWidth(),h=getHeight();
        boolean on=selected.getAsBoolean(),hover=isHoveredOrFocused();
        int background=primary?(hover?0xff396477:0xff2b5060):
                on?(hover?0xff2a4554:0xff223b49):(hover?0xff263b49:0xff1b2c37);
        g.fill(x,y,x+w,y+h,active?background:0xff18232b);
        if(on)g.fill(x,y,x+2,y+h,0xff90b8ca);
        if(isFocused())g.renderOutline(x,y,w,h,INK);
        if(eye) {
            int cx=x+w/2,cy=y+h/2,ink=active?(on?INK:MUTED):0xff62717b;
            g.fill(cx-4,cy-2,cx+4,cy-1,ink);g.fill(cx-4,cy+2,cx+4,cy+3,ink);
            g.fill(cx-5,cy-1,cx-4,cy+2,ink);g.fill(cx+4,cy-1,cx+5,cy+2,ink);
            if(on)g.fill(cx-1,cy-1,cx+1,cy+2,ink);
            else for(int i=-4;i<=4;i++)g.fill(cx+i,cy-i/2,cx+i+1,cy-i/2+1,ink);
            return;
        }
        var font=Minecraft.getInstance().font;
        int padding=swatch==0?5:14;
        String text=getMessage().getString();
        int available=Math.max(1,w-padding-4);
        if(font.width(text)>available)text=font.plainSubstrByWidth(text,Math.max(0,available-font.width("…")))+"…";
        if(swatch!=0)g.fill(x+6,y+h/2-2,x+10,y+h/2+2,swatch);
        int tx=swatch==0?x+(w-font.width(text))/2:x+padding;
        g.drawString(font,text,tx,y+(h-font.lineHeight)/2,active?INK:MUTED,false);
    }
}
