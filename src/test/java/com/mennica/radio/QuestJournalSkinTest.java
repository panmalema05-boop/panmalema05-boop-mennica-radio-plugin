package com.mennica.radio;

import java.nio.ByteBuffer;
import net.runelite.api.widgets.WidgetType;
import org.junit.Test;
import static org.junit.Assert.*;

public class QuestJournalSkinTest {
    private ByteBuffer header(int type) {
        ByteBuffer b=ByteBuffer.allocate(64);
        b.put((byte)-1).put((byte)type).putShort((short)0);
        b.putShort((short)0).putShort((short)0);
        b.putShort((short)512).putShort((short)334);
        b.putInt(0).putShort((short)0).put((byte)0);
        return b;
    }
    @Test public void decodesModelBackground(){
        ByteBuffer b=header(WidgetType.MODEL);
        b.putInt(123456).putShort((short)-12).putShort((short)21);
        b.putShort((short)128).putShort((short)256).putShort((short)512);
        b.putShort((short)900).putShort((short)-1).put((byte)1).putShort((short)0);
        QuestJournalSkin.Definition d=QuestJournalSkin.Definition.read(b.array());
        assertEquals(123456,d.id);assertEquals(512,d.width);assertEquals(334,d.height);
        assertEquals(128,d.rx);assertEquals(256,d.rz);assertEquals(512,d.ry);
        assertEquals(900,d.zoom);assertEquals(-1,d.animation);
        assertEquals(-12,d.offsetX);assertEquals(21,d.offsetY);assertTrue(d.orthogonal);
    }
    @Test public void decodesGraphicBackground(){
        ByteBuffer b=header(WidgetType.GRAPHIC);
        b.putInt(54321).putShort((short)0).put((byte)1).put((byte)0);
        b.put((byte)0).putInt(0).put((byte)0).put((byte)1);
        QuestJournalSkin.Definition d=QuestJournalSkin.Definition.read(b.array());
        assertEquals(54321,d.id);assertTrue(d.tiling);assertTrue(d.flipX);assertFalse(d.flipY);
    }
    @Test public void readsOriginalFontId(){
        ByteBuffer b=header(WidgetType.TEXT);b.putShort((short)497);
        assertEquals(497,QuestJournalSkin.Definition.read(b.array()).id);
    }
    @Test public void rejectsUnavailableData(){
        assertNull(QuestJournalSkin.Definition.read(null));
        assertNull(QuestJournalSkin.Definition.read(new byte[8]));
        assertNull(QuestJournalSkin.Definition.read(new byte[64]));
    }
}
