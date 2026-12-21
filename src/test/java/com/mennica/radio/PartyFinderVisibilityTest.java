package com.mennica.radio;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.awt.Component;
import java.awt.Container;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import javax.swing.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class PartyFinderVisibilityTest {
    private static void set(Object instance,String name,Object value) throws Exception {
        Field field=instance.getClass().getDeclaredField(name);field.setAccessible(true);field.set(instance,value);
    }
    private static Object get(Object instance,String name) throws Exception {
        Field field=instance.getClass().getDeclaredField(name);field.setAccessible(true);return field.get(instance);
    }
    private static JsonObject party(String id,boolean owned,boolean joined,boolean full){
        JsonObject p=new JsonObject();p.addProperty("id",id);p.addProperty("activity",id);p.addProperty("world",330);
        p.addProperty("organizer","Leader");p.addProperty("owned",owned);p.addProperty("joined",joined);
        p.addProperty("capacity",2);JsonArray members=new JsonArray();members.add("Leader");if(full)members.add("Member");p.add("members",members);return p;
    }
    private static void buttons(Container c,List<JButton> out){
        for(Component child:c.getComponents()){if(child instanceof JButton)out.add((JButton)child);if(child instanceof Container)buttons((Container)child,out);}
    }
    @Test public void mutedPartyRemainsJoinableAndFormTracksMembership() throws Exception {
        SwingUtilities.invokeAndWait(()->{
            try {
                PartyFinderManager m=new PartyFinderManager();
                MennicaRadioConfig config=(MennicaRadioConfig)Proxy.newProxyInstance(MennicaRadioConfig.class.getClassLoader(),new Class<?>[]{MennicaRadioConfig.class},(p,method,args)->false);
                set(m,"config",config);JPanel panel=m.buildSidebar();
                JsonArray all=new JsonArray();all.add(party("own",true,true,false));all.add(party("other",false,false,false));all.add(party("full",false,false,true));
                m.render(all);assertFalse(((JPanel)get(m,"creationForm")).isVisible());
                m.muteRecruitment("other");m.render(all);assertTrue(m.isMuted("other"));
                List<JButton> bs=new ArrayList<>();buttons(panel,bs);
                assertTrue(bs.stream().anyMatch(b->b.getText().equals("Masz juz druzyne")&&!b.isEnabled()));
                assertFalse(bs.stream().anyMatch(b->b.getText().equals("Dolacz do druzyny")&&b.isEnabled()));
                assertEquals(3,((JsonArray)get(m,"lastParties")).size());
                JsonArray remaining=new JsonArray();remaining.add(party("other",false,false,false));
                m.render(remaining);assertTrue(((JPanel)get(m,"creationForm")).isVisible());
                assertTrue(m.isMuted("other"));
                bs.clear();buttons(panel,bs);
                assertTrue(bs.stream().anyMatch(b->b.getText().equals("Dolacz do druzyny")&&b.isEnabled()));
            }catch(Exception e){throw new AssertionError(e);}
        });
    }
}
