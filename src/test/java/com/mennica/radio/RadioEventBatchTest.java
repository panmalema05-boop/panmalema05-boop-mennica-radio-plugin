package com.mennica.radio;

import com.google.gson.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class RadioEventBatchTest
{
    private static JsonObject json(String value) { return new JsonParser().parse(value).getAsJsonObject(); }
    @Test public void independentBootstrapAndIncrementalCursors()
    {
        JsonObject p=json("{\"version\":1,\"streams\":{\"radio\":{\"events\":[],\"cursor\":17},\"discord\":{\"events\":[{\"id\":12}],\"cursor\":12}}}");
        JsonObject result=RadioEventBatch.validate(p,5,-1,-1,11);
        assertEquals(17,result.getAsJsonObject("radio").get("cursor").getAsLong());
        assertEquals(12,result.getAsJsonObject("discord").get("cursor").getAsLong());
    }
    @Test public void emptyPagePreservesCursor()
    {
        RadioEventBatch.validate(json("{\"version\":1,\"streams\":{\"radio\":{\"events\":[],\"cursor\":5}}}"),1,5,0,0);
    }
    @Test public void rejectsUnsupportedIncompleteOrSkippedPages()
    {
        String[] invalid={
            "{\"version\":2,\"streams\":{}}",
            "{\"version\":1,\"streams\":{}}",
            "{\"version\":1,\"streams\":{\"radio\":{\"events\":[],\"cursor\":6}}}",
            "{\"version\":1,\"streams\":{\"radio\":{\"events\":[{\"id\":6}],\"cursor\":6}}}",
            "{\"version\":1,\"streams\":{\"radio\":{\"events\":[{\"id\":6,\"message\":\"ok\"},{\"id\":6,\"message\":\"again\"}],\"cursor\":6}}}"
        };
        for(String input:invalid) {
            try { RadioEventBatch.validate(json(input),1,5,0,0); fail("accepted "+input); }
            catch(RuntimeException expected) { }
        }
    }
}
