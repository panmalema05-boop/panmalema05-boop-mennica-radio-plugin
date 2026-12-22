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
        return injected.newBuilder().followRedirects(false).followSslRedirects(false)
            .addNetworkInterceptor(chain -> {
                Request request = chain.request();
                if ("miednica.site".equals(request.url().host()))
                    recordRequest(request.url().encodedPath());
                return chain.proceed(request);
            }).build();
    }

    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger(MennicaNetwork.class);
    private static final java.util.Map<String,Integer> COUNTS = new java.util.TreeMap<>();
    private static long windowStart = System.nanoTime();

    /** Local debug only: fixed endpoint names, no query strings, tokens or payloads. */
    private static synchronized void recordRequest(String path)
    {
        if (!LOG.isDebugEnabled()) return;
        long now = System.nanoTime();
        if (now-windowStart >= java.util.concurrent.TimeUnit.MINUTES.toNanos(1))
        {
            if (!COUNTS.isEmpty()) LOG.debug("Mennica HTTPS previous window ({} seconds): {}", 
                java.util.concurrent.TimeUnit.NANOSECONDS.toSeconds(now-windowStart), COUNTS);
            COUNTS.clear();
            windowStart=now;
        }
        String key = path.matches("/api/(radio/plugin/(pair/(start|status|revoke)|snapshot|status|skip|events-batch|events|listener-events|discord-events|skip-status|current-track)|party-finder)") ? path : "other";
        COUNTS.merge(key,1,Integer::sum);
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
