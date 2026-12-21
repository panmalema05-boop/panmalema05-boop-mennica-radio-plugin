package com.mennica.radio;

import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class ClanAchievementManagerPetParserTest
{
    @Test
    public void extractsPetNameFromBeingFollowedBroadcast()
    {
        assertEquals("Heron", ClanAchievementManager.extractPetName(
            "Swirek14 has a funny feeling like they're being followed: Heron."));
        assertEquals("Heron", ClanAchievementManager.extractPetName(
            "Swirek14 has a funny feeling like  being followed: Heron."));
    }

    @Test
    public void keepsSupportForOlderPetMessageFormats()
    {
        assertEquals("Rocky", ClanAchievementManager.extractPetName(
            "Player received a pet: Rocky."));
        assertEquals("Rocky", ClanAchievementManager.extractPetName(
            "Player has a pet: Rocky."));
    }
}
