package com.mennica.radio;

import com.google.gson.*;

/** Validate the whole versioned envelope before any cursor can advance. */
final class RadioEventBatch
{
    private RadioEventBatch() {}
    private static long integer(JsonElement element)
    {
        if (element == null || !element.isJsonPrimitive() || !element.getAsJsonPrimitive().isNumber()
            || !element.getAsString().matches("0|[1-9][0-9]{0,15}")) throw new IllegalArgumentException("Invalid cursor");
        long n = Long.parseLong(element.getAsString());
        if (n > 9007199254740991L) throw new IllegalArgumentException("Unsafe cursor");
        return n;
    }

    static JsonObject validate(JsonObject payload, int mask, long radio, long listeners, long discord)
    {
        if (payload == null || integer(payload.get("version")) != 1L || !payload.has("streams")
            || !payload.get("streams").isJsonObject() || mask < 1 || mask > 7)
            throw new IllegalArgumentException("Unsupported notification batch");
        JsonObject streams = payload.getAsJsonObject("streams");
        if (streams.size() != Integer.bitCount(mask)) throw new IllegalArgumentException("Incomplete notification batch");
        if ((mask & 1) != 0) validateStream(streams,"radio",radio,true);
        if ((mask & 2) != 0) validateStream(streams,"listeners",listeners,true);
        if ((mask & 4) != 0) validateStream(streams,"discord",discord,false);
        return streams;
    }

    private static void validateStream(JsonObject streams,String name,long after,boolean message)
    {
        JsonObject stream=streams.getAsJsonObject(name);
        if (stream == null || !stream.has("events") || !stream.get("events").isJsonArray())
            throw new IllegalArgumentException("Missing event stream");
        long cursor=integer(stream.get("cursor"));
        JsonArray events=stream.getAsJsonArray("events");
        if (events.size() > 50 || (after < 0 && events.size() != 0))
            throw new IllegalArgumentException("Invalid event page");
        long last=after;
        for (JsonElement element:events)
        {
            JsonObject event=element.getAsJsonObject();
            long id=integer(event.get("id"));
            if (id <= last) throw new IllegalArgumentException("Unsorted event page");
            if (message && (!event.has("message") || !event.get("message").isJsonPrimitive()
                || !event.getAsJsonPrimitive("message").isString()))
                throw new IllegalArgumentException("Invalid event message");
            last=id;
        }
        if (after >= 0 && cursor != last) throw new IllegalArgumentException("Mismatched cursor");
    }
}
