package com.mennica.radio;

import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class ClanSystemMessageClassifierTest
{
    @Test
    public void mirrorsWebhookDropAndClanEventPhrases()
    {
        assertEquals(ClanSystemMessageClassifier.SystemMessageType.DROP,
            ClanSystemMessageClassifier.classify("Player received a drop: Bones (45 coins)."));
        assertEquals(ClanSystemMessageClassifier.SystemMessageType.RAID_DROP,
            ClanSystemMessageClassifier.classify("Player received special loot from a raid: item"));
        assertEquals(ClanSystemMessageClassifier.SystemMessageType.ATTENDANCE,
            ClanSystemMessageClassifier.classify("KAROL has left."));
        assertEquals(ClanSystemMessageClassifier.SystemMessageType.ATTENDANCE,
            ClanSystemMessageClassifier.classify("KAROL has joined."));
        assertEquals(ClanSystemMessageClassifier.SystemMessageType.ATTENDANCE,
            ClanSystemMessageClassifier.classify("KAROL has been invited into the clan by Alice."));
    }

    @Test
    public void classifiesAllWebhookSystemCategories()
    {
        assertEquals(ClanSystemMessageClassifier.SystemMessageType.QUESTS,
            ClanSystemMessageClassifier.classify("Player has completed a quest: Quest"));
        assertEquals(ClanSystemMessageClassifier.SystemMessageType.COLLECTION_LOG,
            ClanSystemMessageClassifier.classify("Player received a new collection log item: item"));
        assertEquals(ClanSystemMessageClassifier.SystemMessageType.PERSONAL_BEST,
            ClanSystemMessageClassifier.classify("Player personal best: 1:00"));
        assertEquals(ClanSystemMessageClassifier.SystemMessageType.PVP,
            ClanSystemMessageClassifier.classify("Player has defeated another player"));
        assertEquals(ClanSystemMessageClassifier.SystemMessageType.PET_DROP,
            ClanSystemMessageClassifier.classify("Player has a funny feeling like"));
        assertEquals(ClanSystemMessageClassifier.SystemMessageType.PET_DROP,
            ClanSystemMessageClassifier.classify("Swirek14 has a funny feeling like they're being followed: Heron"));
        assertEquals(ClanSystemMessageClassifier.SystemMessageType.PET_DROP,
            ClanSystemMessageClassifier.classify("Swirek14 has a funny feeling like <switch,int_p1,he's,she's,they're> being followed: Heron"));
        assertEquals(ClanSystemMessageClassifier.SystemMessageType.PET_DROP,
            ClanSystemMessageClassifier.classify("Player received a pet: Rocky."));
        assertEquals(ClanSystemMessageClassifier.SystemMessageType.PET_DROP,
            ClanSystemMessageClassifier.classify("Player has a pet: Rocky."));
        assertEquals(ClanSystemMessageClassifier.SystemMessageType.LEVEL_UP,
            ClanSystemMessageClassifier.classify("Player has reached level 99"));
        assertEquals(ClanSystemMessageClassifier.SystemMessageType.COMBAT_ACHIEVEMENTS,
            ClanSystemMessageClassifier.classify("Player has completed a combat task"));
        assertEquals(ClanSystemMessageClassifier.SystemMessageType.CLUE_DROP,
            ClanSystemMessageClassifier.classify("Player received a clue item: item"));
        assertEquals(ClanSystemMessageClassifier.SystemMessageType.DIARY,
            ClanSystemMessageClassifier.classify("Player has completed the Lumbridge diary."));
        assertEquals(ClanSystemMessageClassifier.SystemMessageType.UNKNOWN,
            ClanSystemMessageClassifier.classify("Some future system notification"));
    }
}
