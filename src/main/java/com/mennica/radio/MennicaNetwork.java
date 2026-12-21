package com.mennica.radio;

import okhttp3.Call;
import okhttp3.OkHttpClient;
import okhttp3.Request;

/** Shared request metadata and the allowlisted radio server. */
final class MennicaNetwork
{
    static final String BASE = "https://miednica.site";
    private static final String USER_AGENT =
        "Radio-Mennica (https://github.com/menaakkpp-sys/mennica-radio-plugin)";

    private MennicaNetwork() {}

    static String serverBase(String configured)
    {
        String value = configured == null ? "" : configured.trim();
        while (value.endsWith("/")) value = value.substring(0, value.length() - 1);
        return BASE.equals(value) ? BASE : "";
    }

    /** Derive the restricted HTTP client once during module startup, not per request. */
    static OkHttpClient client(OkHttpClient injected)
    {
        return injected.newBuilder().followRedirects(false).followSslRedirects(false).build();
    }

    static Request.Builder request(Object owner)
    {
        return new Request.Builder().header("User-Agent", USER_AGENT).tag(owner);
    }

    /** Cancel only requests whose owner tag matches the supplied module. */
    static void cancelCalls(OkHttpClient client, Object owner)
    {
        for (Call call : client.dispatcher().queuedCalls())
        {
            if (call.request().tag() == owner) call.cancel();
        }
        for (Call call : client.dispatcher().runningCalls())
        {
            if (call.request().tag() == owner) call.cancel();
        }
    }
}
