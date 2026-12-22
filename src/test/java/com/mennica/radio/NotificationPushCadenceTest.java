package com.mennica.radio;
import org.junit.Test;
import java.util.concurrent.TimeUnit;
import static org.junit.Assert.*;
public class NotificationPushCadenceTest {
    private static long sec(long n){return TimeUnit.SECONDS.toNanos(n);}
    @Test public void initialThenOnePerTwoMinutesWhenQuiet(){
        NotificationPushCadence c=new NotificationPushCadence();
        assertTrue(c.isDue(0,false));c.attempted(0);
        assertFalse(c.isDue(sec(119),false));assertTrue(c.isDue(sec(120),false));
    }
    @Test public void invalidationsDuringRequestCoalesceWithoutLoss(){
        NotificationPushCadence c=new NotificationPushCadence();c.attempted(0);
        c.invalidate();c.invalidate();assertFalse(c.isDue(sec(4),false));assertTrue(c.isDue(sec(5),false));
        c.attempted(sec(5));assertFalse(c.isDue(sec(10),false));c.invalidate();assertTrue(c.isDue(sec(10),false));
    }
    @Test public void backlogAndReconnect(){
        NotificationPushCadence c=new NotificationPushCadence();c.attempted(0);
        assertTrue(c.isDue(sec(5),true));c.reset();assertTrue(c.isDue(sec(6),false));
    }
}
