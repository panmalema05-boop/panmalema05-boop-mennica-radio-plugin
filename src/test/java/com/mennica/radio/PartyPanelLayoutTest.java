package com.mennica.radio;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Rectangle;
import javax.swing.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class PartyPanelLayoutTest {
    private static void layout(Container c){
        c.doLayout();
        for(Component child:c.getComponents())if(child instanceof Container)layout((Container)child);
    }
    private static void checkRows(Container c){
        if(c instanceof PartyPanelLayout.Stack||c instanceof PartyPanelLayout.Row){
            for(Component child:c.getComponents())if(child.isVisible()){
                Rectangle b=child.getBounds();
                assertTrue("Negative x for "+child,b.x>=0);
                assertTrue("Overflow "+child.getClass().getSimpleName()+" "+b+" in "+c.getWidth(),b.x+b.width<=c.getWidth());
                assertTrue("Negative width "+b,b.width>=0);
                if(child instanceof JButton){
                    JButton button=(JButton)child;
                    assertTrue("Clipped button: "+button.getText(),button.getFontMetrics(button.getFont()).stringWidth(button.getText())<=b.width-button.getInsets().left-button.getInsets().right);
                }
            }
        }
        for(Component child:c.getComponents())if(child instanceof Container)checkRows((Container)child);
    }
    @Test public void actualSidebarAndLongPartyFitViewport() throws Exception {
        SwingUtilities.invokeAndWait(()->{
            PartyFinderManager manager=new PartyFinderManager();
            JPanel panel=manager.buildSidebar();
            JScrollPane scroller=(JScrollPane)panel.getComponent(0);
            PartyPanelLayout.Stack content=(PartyPanelLayout.Stack)scroller.getViewport().getView();
            JsonObject party=new JsonObject();party.addProperty("id","test");party.addProperty("activity","Very long recruitment title for a clan boss trip with friends");
            party.addProperty("world",330);party.addProperty("organizer","LongNickname");party.addProperty("owned",false);party.addProperty("joined",false);party.addProperty("capacity",100);
            JsonArray members=new JsonArray();members.add("LongNickname");members.add("Testowy1");party.add("members",members);
            content.add(manager.card(party));
            for(int width:new int[]{225,242,300}){
                panel.setSize(width,600);
                for(int pass=0;pass<4;pass++)layout(panel);
                assertTrue(content.getScrollableTracksViewportWidth());
                assertEquals(scroller.getViewport().getExtentSize().width,content.getWidth());
                assertTrue(content.getPreferredSize().height>0);
                checkRows(content);
            }
        });
    }
    @Test public void rowsFillWidthWithoutPreferredSizeOverflow() throws Exception {
        SwingUtilities.invokeAndWait(()->{
            PartyPanelLayout.Stack stack=new PartyPanelLayout.Stack();
            JTextArea longText=new JTextArea("long description ".repeat(20));longText.setLineWrap(true);longText.setWrapStyleWord(true);
            JPanel row=new PartyPanelLayout.Row(4);row.add(new JLabel("WORLD"),java.awt.BorderLayout.WEST);row.add(new JLabel("330"),java.awt.BorderLayout.EAST);
            stack.add(longText);stack.add(row);
            stack.setSize(190,stack.heightFor(190));layout(stack);
            assertEquals(190,longText.getWidth());assertEquals(190,row.getWidth());
            assertTrue(longText.getHeight()>longText.getFontMetrics(longText.getFont()).getHeight());
            checkRows(stack);
        });
    }
}
