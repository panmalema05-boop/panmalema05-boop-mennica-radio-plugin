package com.mennica.radio;

import java.util.Arrays;
import java.awt.image.BufferedImage;
import java.lang.reflect.Proxy;
import net.runelite.api.Model;
import org.junit.Test;
import static org.junit.Assert.*;

public class QuestParchmentRendererTest {
    @Test public void actualModelPathProducesOpaqueCenterAndTransparentMargins(){
        Model mesh=(Model)Proxy.newProxyInstance(Model.class.getClassLoader(),new Class<?>[]{Model.class},(p,m,a)->{
            switch(m.getName()){
                case "getVerticesCount":return 4;
                case "getFaceCount":return 2;
                case "getVerticesX":return new float[]{0,100,100,0};
                case "getVerticesY":return new float[]{0,0,50,50};
                case "getVerticesZ":return new float[]{0,0,0,0};
                case "getFaceIndices1":return new int[]{0,0};
                case "getFaceIndices2":return new int[]{1,2};
                case "getFaceIndices3":return new int[]{2,3};
                case "getFaceColors1":return new int[]{6200,6200};
                case "getFaceColors2":return new int[]{6200,6200};
                case "getFaceColors3":return new int[]{-1,-1};
                case "getFaceTransparencies":case "getFaceTextures":case "getUnlitFaceColors":return null;
                default:throw new UnsupportedOperationException(m.getName());
            }
        });
        BufferedImage result=QuestParchmentRenderer.render(mesh,null,new QuestJournalSkin.Definition(),512,334);
        assertNotNull(result);
        assertEquals(255,result.getRGB(256,167)>>>24);
        assertEquals(0,result.getRGB(0,0)>>>24);
    }
    @Test public void nearerFaceWinsRegardlessOfDrawOrder(){
        int[] pixels=new int[100];double[] depth=new double[100];Arrays.fill(depth,Double.POSITIVE_INFINITY);
        QuestParchmentRenderer.triangle(pixels,depth,10,10,1,1,1,8,1,1,1,8,1,0xabcdef,0xabcdef,0xabcdef,255);
        QuestParchmentRenderer.triangle(pixels,depth,10,10,1,1,3,8,1,3,1,8,3,0x222222,0x222222,0x222222,255);
        assertEquals(0xffabcdef,pixels[22]);
        assertEquals(0,pixels[99]);
    }
}
