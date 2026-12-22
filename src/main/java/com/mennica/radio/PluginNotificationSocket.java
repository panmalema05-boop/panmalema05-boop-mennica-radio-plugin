package com.mennica.radio;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import okhttp3.*;
import java.util.concurrent.TimeUnit;

/** Shared native event socket; private session authentication is restricted to the official endpoint. */
final class PluginNotificationSocket
{
    private final NotificationPushCadence cadence = new NotificationPushCadence();
    private WebSocket socket;
    private boolean ready, unsupported, cofferReady;
    private int protocolFallback;
    private long optionalRecoveryAt;
    private boolean skipPending, skipSuspended;
    private long skipSentAt, skipConfirmedAt, skipSessionRevision, skipGeneration;
    private String skipKey;
    private JsonObject skipState;
    synchronized boolean skipHealthy(String key,long generation,long now){
        return !skipSuspended&&ready&&trackReady&&sessionReady()&&key.equals(skipKey)&&generation==skipGeneration&&sessionRevision==skipSessionRevision&&skipConfirmedAt!=0&&now-skipConfirmedAt<TimeUnit.SECONDS.toNanos(10);
    }
    synchronized JsonObject takeSkipState(String key,long generation){
        JsonObject result=skipState;skipState=null;
        return key.equals(skipKey)&&generation==skipGeneration&&sessionRevision==skipSessionRevision?result:null;
    }
    synchronized void requestSkip(String video,long started,long generation,long now){
        if(skipSuspended||!ready||!trackReady||!sessionReady()||sessionConfirmedAt==0||sessionRequestRevision!=sessionRevision||socket==null||skipPending||(skipSentAt!=0&&now-skipSentAt<TimeUnit.SECONDS.toNanos(5)))return;
        String key=video+":"+started;
        if(!key.equals(skipKey)||generation!=skipGeneration||skipSessionRevision!=sessionRevision)skipConfirmedAt=0;
        skipKey=key;skipGeneration=generation;skipSessionRevision=sessionRevision;skipSentAt=now;skipState=null;
        JsonObject m=new JsonObject();m.addProperty("version",1);m.addProperty("type","plugin-skip-read");m.addProperty("videoId",video);m.addProperty("startedAt",started);
        skipPending=socket.send(m.toString());
    }
    private void resetSkip(){skipPending=false;skipSentAt=0;skipConfirmedAt=0;skipKey=null;skipState=null;}
    private boolean trackReady, trackPending, trackSuspended, sessionSuspended;
    private long trackSentAt, trackConfirmedAt;
    private boolean trackEmpty;
    private JsonObject trackState;
    synchronized boolean trackReplyPending(long now){return ready&&trackReady&&trackPending&&now-trackSentAt<TimeUnit.SECONDS.toNanos(2);}
    synchronized boolean trackHealthy(long now){return ready&&trackReady&&trackConfirmedAt!=0&&now-trackConfirmedAt<TimeUnit.SECONDS.toNanos(trackEmpty?25:10);}
    synchronized JsonObject takeTrackState(){JsonObject result=trackState;trackState=null;return result;}
    synchronized void requestTrack(long now){
        if(!ready||!trackReady||socket==null||trackPending||(trackSentAt!=0&&now-trackSentAt<TimeUnit.SECONDS.toNanos(trackEmpty?15:5)))return;
        trackSentAt=now;trackPending=socket.send("{\"version\":1,\"type\":\"plugin-track-read\"}");
    }
    private void resetTrack(){trackReady=false;trackPending=false;trackSentAt=0;trackConfirmedAt=0;trackState=null;trackEmpty=false;}
    private boolean sessionReady;
    private boolean sessionAllowed;
    private String socketBase;
    private long sessionRevision;
    private long sessionSentAt;
    private boolean sessionPending;
    private JsonObject sessionStatus;
    private String sessionToken;
    private long sessionRequestRevision;
    private long sessionConfirmedAt;
    synchronized boolean sessionReplyPending(String token,long now){return sessionReady()&&sessionPending&&token.equals(sessionToken)&&sessionRequestRevision==sessionRevision&&now-sessionSentAt<TimeUnit.SECONDS.toNanos(2);}
    synchronized boolean skipReplyPending(String key,long generation,long now){return ready&&trackReady&&sessionReady()&&skipPending&&key.equals(skipKey)&&generation==skipGeneration&&sessionRevision==skipSessionRevision&&now-skipSentAt<TimeUnit.SECONDS.toNanos(2);}
    synchronized boolean sessionHealthy(String token,long now){return sessionReady()&&token.equals(sessionToken)&&sessionConfirmedAt!=0&&sessionRequestRevision==sessionRevision&&now-sessionConfirmedAt<TimeUnit.SECONDS.toNanos(60);}
    synchronized boolean sessionNeedsRefresh(String token,long now){return !sessionHealthy(token,now)||now-sessionConfirmedAt>=TimeUnit.SECONDS.toNanos(45);}
    synchronized JsonObject takeSessionStatus(String token){if(!token.equals(sessionToken)||sessionRequestRevision!=sessionRevision)return null;return takeSessionStatus();}
    synchronized boolean requestSession(String token,long now){
        if(!sessionReady()||socket==null||sessionPending||token==null||!token.matches("[A-Za-z0-9_-]{40,60}"))return false;
        if(sessionSentAt!=0&&now-sessionSentAt<TimeUnit.SECONDS.toNanos(6))return false;
        JsonObject m=new JsonObject();m.addProperty("version",1);m.addProperty("type","private-session-auth");m.addProperty("token",token);
        if(!token.equals(sessionToken)||sessionRequestRevision!=sessionRevision)sessionConfirmedAt=0;
        sessionStatus=null;sessionToken=token;sessionRequestRevision=sessionRevision;sessionSentAt=now;sessionPending=socket.send(m.toString());return sessionPending;
    }
    synchronized JsonObject takeSessionStatus(){JsonObject result=sessionStatus;sessionStatus=null;return result;}
    private void resetSession(){sessionReady=false;sessionRevision++;sessionPending=false;sessionSentAt=0;sessionStatus=null;sessionToken=null;sessionConfirmedAt=0;}
    synchronized boolean sessionReady(){return ready&&sessionReady&&sessionAllowed;}
    synchronized long sessionRevision(){return sessionRevision;}
    private boolean partyReady, leaseReady, leaseAuthenticated;
    private long leaseSentAt, leaseAckAt;
    private boolean leasePending, leaseSuspended;
    synchronized boolean leaseHealthy(long now){return ready && leaseReady && leaseAuthenticated && leaseAckAt!=0 && now-leaseAckAt<java.util.concurrent.TimeUnit.SECONDS.toNanos(15);}
    synchronized void tickPartyLease(String token,int world,long now){
        if(leaseSuspended||!ready||!leaseReady||socket==null)return;
        if(leasePending){
            if(now-leaseSentAt>=TimeUnit.SECONDS.toNanos(10)){resetLease();leaseSuspended=true;scheduleOptionalRecovery(now);}
            return;
        }
        if(leaseSentAt!=0 && now-leaseSentAt<TimeUnit.SECONDS.toNanos(10))return;
        JsonObject m=new JsonObject();m.addProperty("version",1);
        if(!leaseAuthenticated){m.addProperty("type","party-auth");m.addProperty("token",token);}
        else{m.addProperty("type","party-renew");m.addProperty("world",world);leasePending=true;}
        leaseSentAt=now;if(!socket.send(m.toString())){leaseAckAt=0;leasePending=false;}
    }
    private void resetLease(){leaseReady=false;leaseAuthenticated=false;leasePending=false;leaseSentAt=0;leaseAckAt=0;}
    private long partyRevision;
    private final java.util.Map<String,JsonObject> partyLeases=new java.util.HashMap<>();
    synchronized java.util.Map<String,JsonObject> partyLeaseSnapshot(){return new java.util.HashMap<>(partyLeases);}

    synchronized boolean partyReady(){return ready && partyReady;}
    synchronized long partyRevision(){return partyRevision;}
    private volatile String cofferValue;
    private long cofferUpdatedAt;
    synchronized boolean cofferReady() { return ready && cofferReady; }
    synchronized CofferSnapshot cofferSnapshot() { return cofferReady() && cofferValue!=null ? new CofferSnapshot(cofferValue,cofferUpdatedAt):null; }
    static final class CofferSnapshot {
        final String value; final long updatedAt;
        CofferSnapshot(String value,long updatedAt){this.value=value;this.updatedAt=updatedAt;}
    }
    private long openedAt, retryAt = Long.MIN_VALUE;
    private int failures;

    synchronized void reset() {
        stop();
        unsupported=false; protocolFallback=0; failures=0; retryAt=Long.MIN_VALUE;
    }
    synchronized void stop() {
        WebSocket old=socket; socket=null; ready=false; cofferReady=false; partyReady=false;partyLeases.clear();resetLease();resetSession();resetTrack();resetSkip();sessionAllowed=false;socketBase=null; optionalRecoveryAt=0; skipSuspended=false; leaseSuspended=false;trackSuspended=false;sessionSuspended=false; partyRevision++; cofferValue=null; cofferUpdatedAt=0;
        if(old!=null) old.cancel();
        cadence.reset();
    }
    synchronized boolean ready() { return ready; }
    void invalidate() { cadence.invalidate(); }
    boolean isDue(long now,boolean backlog) { return cadence.isDue(now,backlog); }
    void attempted(long now) { cadence.attempted(now); }

    synchronized void tick(OkHttpClient http,String base,long now)
    {
        if(socket!=null&&!base.equals(socketBase))reset();
        if(unsupported)return;
        if(socket!=null) {
            // Reconnect only after a cooldown; replies have no request ID, so retrying on the same socket is unsafe.
            if(optionalRecoveryAt!=0&&now-optionalRecoveryAt>=0){fail(socket,false,now);return;}
            if(skipPending&&now-skipSentAt>=TimeUnit.SECONDS.toNanos(10)){resetSkip();skipSuspended=true;scheduleOptionalRecovery(now);}
            if(trackPending&&now-trackSentAt>=TimeUnit.SECONDS.toNanos(10)){resetTrack();trackSuspended=true;resetSkip();scheduleOptionalRecovery(now);}
            if(sessionPending&&now-sessionSentAt>=TimeUnit.SECONDS.toNanos(10)){resetSession();sessionSuspended=true;resetSkip();scheduleOptionalRecovery(now);}
            if(!ready && now-openedAt>=TimeUnit.SECONDS.toNanos(15)) fail(socket,false,now);
            return;
        }
        if(retryAt!=Long.MIN_VALUE && now<retryAt)return;
        openedAt=now;
        socketBase=base;
        sessionAllowed=protocolFallback<=1&&"https://miednica.site".equals(base);
        try {
            Request request=MennicaNetwork.request(this).url(base+"/api/realtime/plugin-events"+(protocolFallback==0&&"https://miednica.site".equals(base)?"?coffer=1&party=1&lease=1&session=1&track=1":protocolFallback==1&&"https://miednica.site".equals(base)?"?coffer=1&party=1&lease=1&session=1":protocolFallback<=2?"?coffer=1&party=1&lease=1":protocolFallback==3?"?coffer=1&party=1":protocolFallback==4?"?coffer=1":"")).build();
            OkHttpClient nativeClient=http.newBuilder().cookieJar(CookieJar.NO_COOKIES)
                .authenticator(Authenticator.NONE).proxyAuthenticator(Authenticator.NONE)
                .followRedirects(false).followSslRedirects(false)
                .pingInterval(0,TimeUnit.SECONDS).build();
            socket=nativeClient.newWebSocket(request,new WebSocketListener(){
                @Override public void onMessage(WebSocket ws,String raw) { receive(ws,raw); }
                @Override public void onClosing(WebSocket ws,int code,String reason) {
                    fail(ws,code==1008,System.nanoTime());
                }
                @Override public void onClosed(WebSocket ws,int code,String reason) {
                    fail(ws,code==1008,System.nanoTime());
                }
                @Override public void onFailure(WebSocket ws,Throwable error,Response response) {
                    int code=response==null?0:response.code();
                    // Old API/static page or incompatible policy: just use HTTP for this session.
                    boolean unavailable=code==200 || (code>=400 && code<500 && code!=429);
                    synchronized (PluginNotificationSocket.this) {
                        if(ws==socket && code==400 && protocolFallback<5){protocolFallback++;fail(ws,false,System.nanoTime());}
                        else fail(ws,unavailable,System.nanoTime());
                    }
                }
            });
        } catch(RuntimeException e) {
            scheduleRetry(now);
        }
    }
    private synchronized void receive(WebSocket ws,String raw) {
        if(ws!=socket)return;
        try {
            if(raw.length()>(sessionAllowed?4096:256))throw new IllegalArgumentException();
            JsonObject m=new JsonParser().parse(raw).getAsJsonObject();
            if(!m.get("version").getAsString().equals("1"))throw new IllegalArgumentException();
            String type=m.get("type").getAsString();
            if("plugin-coffer-value".equals(type) && ready && cofferReady && m.size()==4) {
                String value=m.get("value").getAsString(); long ts=m.get("updatedAt").getAsLong();
                if(value.isEmpty()||value.length()>40||ts<=0)throw new IllegalArgumentException();
                if(ts>=cofferUpdatedAt){cofferUpdatedAt=ts;cofferValue=value;}
                return;
            }
            if(leaseSuspended && m.size()==3 && ("party-auth-ack".equals(type)||"party-renew-ack".equals(type)))return;
            if(leaseReady && m.size()==3 && ("party-auth-ack".equals(type)||"party-renew-ack".equals(type))){
                boolean success=m.get("success").getAsBoolean();
                if("party-auth-ack".equals(type))leaseAuthenticated=success;
                else if(leasePending){leasePending=false;leaseAckAt=success?leaseSentAt:0;}
                return;
            }
            if("plugin-party-lease".equals(type)&&ready&&partyReady&&m.size()==5){
                String id=m.get("id").getAsString();long expires=m.get("expires").getAsLong();
                if(!id.matches("[a-fA-F0-9-]{36}")||expires<=0||!m.has("world"))throw new IllegalArgumentException();
                partyLeases.entrySet().removeIf(e->e.getValue().get("expires").getAsLong()<System.currentTimeMillis()-60000);
                JsonObject old=partyLeases.get(id);
                if((old!=null||partyLeases.size()<256)&&(old==null||expires>=old.get("expires").getAsLong()))partyLeases.put(id,m);
                return;
            }
            if("private-session-status".equals(type)&&sessionReady()&&sessionPending){
                sessionPending=false;
                if(m.has("success")&&m.get("success").getAsBoolean()&&m.has("paired")&&m.has("active")&&sessionRequestRevision==sessionRevision){sessionStatus=m;sessionConfirmedAt=sessionSentAt;}else sessionConfirmedAt=0;
                return;
            }
            if("plugin-skip-state".equals(type)&&ready&&trackReady&&skipPending){
                skipPending=false;
                if(m.has("success")&&m.get("success").getAsBoolean()&&m.has("status")&&m.get("status").isJsonObject()&&m.has("videoId")&&m.has("startedAt")&&(m.get("videoId").getAsString()+":"+m.get("startedAt").getAsLong()).equals(skipKey)&&sessionRevision==skipSessionRevision){skipState=m.getAsJsonObject("status");skipConfirmedAt=skipSentAt;}else skipConfirmedAt=0;
                return;
            }
            if("plugin-track-state".equals(type)&&ready&&trackReady&&trackPending){
                trackPending=false;
                if(m.has("success")&&m.get("success").getAsBoolean()&&m.has("track")&&m.get("track").isJsonObject()){JsonObject candidate=m.getAsJsonObject("track");if(candidate.has("videoId")&&candidate.has("title")&&candidate.has("startedAt")&&candidate.has("playing")){trackState=candidate;trackEmpty=candidate.get("videoId").isJsonNull();trackConfirmedAt=trackSentAt;}else trackConfirmedAt=0;}else trackConfirmedAt=0;
                return;
            }
            // Ignore late replies to a timed-out optional request; never apply stale state.
            if("plugin-track-state".equals(type)||"private-session-status".equals(type)||"plugin-skip-state".equals(type))return;
            if(m.size()!=2)throw new IllegalArgumentException();
            if("plugin-track-ready".equals(type)&&ready&&sessionAllowed&&protocolFallback==0)trackReady=!trackSuspended;
            else if("private-session-ready".equals(type)&&ready&&sessionAllowed)sessionReady=!sessionSuspended;
            else if("private-session-invalidated".equals(type)&&ready&&sessionReady)sessionRevision++;
            else if("plugin-coffer-ready".equals(type) && ready) cofferReady=true;
            else if("plugin-party-lease-ready".equals(type) && ready && partyReady)leaseReady=!leaseSuspended;
            else if("plugin-party-ready".equals(type) && ready){partyReady=true;partyRevision++;}
            else if("plugin-party-invalidated".equals(type) && ready && partyReady)partyRevision++;
            else if("plugin-events-ready".equals(type)) {ready=true;failures=0;cadence.reset();}
            else if("plugin-events-invalidated".equals(type) && ready) cadence.invalidate();
            else throw new IllegalArgumentException();
        }catch(RuntimeException e){fail(ws,true,System.nanoTime());}
    }
    private synchronized void fail(WebSocket ws,boolean permanent,long now) {
        if(ws!=socket)return;
        socket=null;ready=false;cofferReady=false;partyReady=false;partyLeases.clear();resetLease();resetSession();resetTrack();resetSkip();sessionAllowed=false;socketBase=null;optionalRecoveryAt=0;skipSuspended=false;leaseSuspended=false;trackSuspended=false;sessionSuspended=false;partyRevision++;cofferValue=null;cofferUpdatedAt=0;ws.cancel();
        if(permanent)unsupported=true;
        else scheduleRetry(now);
    }
    private void scheduleOptionalRecovery(long now){
        if(optionalRecoveryAt==0)optionalRecoveryAt=now+TimeUnit.SECONDS.toNanos(300+java.util.concurrent.ThreadLocalRandom.current().nextInt(0,31));
    }
    private void scheduleRetry(long now) {
        failures=Math.min(4, failures+1);
        // 60/120/240/300s, jitter to avoid synchronized reconnects after an outage.
        long seconds=Math.min(300,60L<<(failures-1));
        retryAt=now+TimeUnit.SECONDS.toNanos(seconds+java.util.concurrent.ThreadLocalRandom.current().nextInt(0,16));
    }
}
