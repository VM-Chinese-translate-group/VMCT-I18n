package com.bawnorton.super_early;

import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL11.*;
import net.minecraftforge.fml.earlydisplay.*;
import java.nio.*;
import java.nio.file.*;

public class Smoke {
    public static void main(String[] args) throws Exception {
        boolean zh = args[0].equals("zh_cn");
        if (zh != "已用时 59 秒".equals(VmctLabels.translate("59s elapsed"))
                || VmctLabels.translate("Loading unknown mod") != null) throw new AssertionError();
        if (!glfwInit()) throw new IllegalStateException("GLFW");
        glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE);
        long window = glfwCreateWindow(810, 225, "test", 0, 0);
        if (window == 0) throw new IllegalStateException("GL context");
        glfwMakeContextCurrent(window);
        org.lwjgl.opengl.GL.createCapabilities();
        var shader = new ElementShader();
        shader.init();
        shader.activate();
        shader.updateScreenSizeUniform(810,225);
        var context = new RenderElement.DisplayContext(810,225,1,shader,ColourScheme.BLACK,null);
        var buffer = new SimpleBufferBuilder(200000);
        var font = new SimpleFont("Monocraft.ttf",1,200000,6);
        var ctor = StartupScreenRenderer.class.getDeclaredConstructor(SimpleFont.class);
        ctor.setAccessible(true);
        var renderer = ctor.newInstance(font);
        var label = StartupScreenRenderer.class.getDeclaredMethod("label", SimpleBufferBuilder.class,
                RenderElement.DisplayContext.class,int.class,int.class,String.class,int.class,int.class);
        label.setAccessible(true);
        glClearColor(.16f,.14f,.12f,1);
        glClear(GL_COLOR_BUFFER_BIT);
        glEnable(GL_BLEND);
        glBlendFunc(GL_SRC_ALPHA,GL_ONE_MINUS_SRC_ALPHA);
        String[] labels = {"STARTING","EARLY","Loading bootstrap resources","59s elapsed",
                           "METRICS","MEMORY","2181 / 15776 MB","CPU","35%"};
        int[] ys = {24,56,81,24,24,56,81,133,158};
        for(int i=0;i<labels.length;i++){
            int x = i==3 ? 518-VmctLabels.width(font,labels[i]) : i>=4 ? 542 : 26;
            label.invoke(renderer,buffer,context,x,ys[i],labels[i],i==0||i==4 ? 0xff1055ff : -1,i>=4 ? 782 : 518);
        }
        ByteBuffer pixels = ByteBuffer.allocateDirect(810*225*3);
        glPixelStorei(GL_PACK_ALIGNMENT,1);
        glReadPixels(0,0,810,225,GL_RGB,GL_UNSIGNED_BYTE,pixels);
        if (glGetError()!=GL_NO_ERROR) throw new AssertionError("GL error");
        var image = new java.awt.image.BufferedImage(810,225,1);
        for(int y=0;y<225;y++) for(int x=0;x<810;x++)
            image.setRGB(x,y, (pixels.get()&255)<<16 | (pixels.get()&255)<<8 | (pixels.get()&255));
        javax.imageio.ImageIO.write(image,"png",Path.of(args[0]+".png").toFile());
        glfwTerminate();
    }
}
