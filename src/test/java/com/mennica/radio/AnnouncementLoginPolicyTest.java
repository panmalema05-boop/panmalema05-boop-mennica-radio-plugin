package com.mennica.radio;

import org.junit.Test;
import static org.junit.Assert.*;

public class AnnouncementLoginPolicyTest {
    @Test public void opensOnEveryNewLoginByDefault(){
        assertTrue(AnnouncementBoardManager.shouldAutoOpen(false,false,"2026-12-17","2026-12-17"));
        assertFalse(AnnouncementBoardManager.shouldAutoOpen(true,false,"2026-12-17","2026-12-17"));
    }
    @Test public void dailyLimitOnlyAppliesWhenSelected(){
        assertFalse(AnnouncementBoardManager.shouldAutoOpen(false,true,"2026-12-17","2026-12-17"));
        assertTrue(AnnouncementBoardManager.shouldAutoOpen(false,true,"2026-12-18","2026-12-17"));
        assertTrue(AnnouncementBoardManager.shouldAutoOpen(false,true,"2026-12-17",null));
    }
    @Test public void cofferCountsAsBoardContentEvenWithoutEvents(){
        assertTrue(AnnouncementBoardManager.hasBoardContent(false,0,"0 GP"));
        assertTrue(AnnouncementBoardManager.hasBoardContent(false,1,null));
        assertTrue(AnnouncementBoardManager.hasBoardContent(true,0,null));
        assertFalse(AnnouncementBoardManager.hasBoardContent(false,0,null));
    }
}
