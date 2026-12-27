package local.virtualores.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;

/** One retained GPU batch, using Minecraft's own GUI shader and render state. */
final class PreviewMesh implements AutoCloseable {
    private final VertexBuffer buffer=new VertexBuffer(VertexBuffer.Usage.DYNAMIC);

    static final class Builder implements AutoCloseable {
        private final ByteBufferBuilder memory=new ByteBufferBuilder(786432);
        private final BufferBuilder vertices=new BufferBuilder(memory,VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_COLOR);

        void rect(int x1,int y1,int x2,int y2,int color) {
            quad(x1,y1,x1,y2,x2,y2,x2,y1,color);
        }
        void line(int x1,int y1,int x2,int y2,int color) {
            double dx=x2-(double)x1,dy=y2-(double)y1,length=Math.hypot(dx,dy);
            if(length==0)return;
            float nx=(float)(-dy/length*.5),ny=(float)(dx/length*.5);
            quad(x1+nx,y1+ny,x2+nx,y2+ny,x2-nx,y2-ny,x1-nx,y1-ny,color);
        }
        private void quad(float ax,float ay,float bx,float by,float cx,float cy,float dx,float dy,int color) {
            vertices.addVertex(ax,ay,0).setColor(color);
            vertices.addVertex(bx,by,0).setColor(color);
            vertices.addVertex(cx,cy,0).setColor(color);
            vertices.addVertex(dx,dy,0).setColor(color);
        }
        void upload(PreviewMesh target) {
            target.buffer.bind();
            try { target.buffer.upload(vertices.buildOrThrow()); }
            finally { VertexBuffer.unbind(); }
        }
        @Override public void close() { memory.close(); }
    }

    void draw(GuiGraphics graphics) {
        // Finish GUI background before bypassing its immediate-mode buffer.
        graphics.flush();
        RenderType type=RenderType.gui();
        type.setupRenderState();
        try {
            buffer.bind();
            buffer.drawWithShader(new org.joml.Matrix4f(RenderSystem.getModelViewMatrix()).mul(graphics.pose().last().pose()),
                    RenderSystem.getProjectionMatrix(),RenderSystem.getShader());
        } finally {
            VertexBuffer.unbind();
            type.clearRenderState();
        }
    }
    @Override public void close() { buffer.close(); }
}
