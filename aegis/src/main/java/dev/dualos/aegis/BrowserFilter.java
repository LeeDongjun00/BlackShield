package dev.dualos.aegis;

import android.content.res.AssetManager;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;

final class BrowserFilter {
    private static CompletableFuture<Set<String>> shared;
    private static final Set<String> networks=Set.of(
        "doubleclick.net","googlesyndication.com","googleadservices.com","adservice.google.com",
        "adnxs.com","criteo.com","criteo.net","taboola.com","outbrain.com","popads.net",
        "popcash.net","propellerads.com","adsterra.com","exoclick.com","trafficjunky.net",
        "adfit.kakao.com","ad.daum.net","ad.naver.com","adcr.naver.com","adpost.naver.com");
    private final CompletableFuture<Set<String>> rules;
    private final Set<String> paused=java.util.concurrent.ConcurrentHashMap.newKeySet();
    private volatile String page="";
    final AtomicInteger blocked=new AtomicInteger();

    BrowserFilter(AssetManager assets){
        synchronized(BrowserFilter.class){
            if(shared==null)shared=CompletableFuture.supplyAsync(()->load(assets));
            rules=shared;
        }
    }

    static String normalize(String host){
        if(host==null)return "";
        String value=host.toLowerCase(Locale.ROOT);
        return value.endsWith(".")?value.substring(0,value.length()-1):value;
    }

    private static Set<String> load(AssetManager assets){
        Set<String> result=new HashSet<>();
        try(var reader=new BufferedReader(new InputStreamReader(assets.open("adaway.txt"),StandardCharsets.UTF_8))){
            String line;
            while((line=reader.readLine())!=null){
                if(!line.startsWith("127.0.0.1 "))continue;
                String domain=line.substring(10).trim();
                if(domain.contains(".") && !domain.contains(" "))result.add(normalize(domain));
            }
        }catch(IOException error){
            android.util.Log.w("BrowserFilter","AdAway list unavailable",error);
        }
        return result;
    }

    String currentHost(){return page;}
    void start(String host){page=normalize(host);}
    boolean enabled(String host){return !paused.contains(normalize(host));}
    void toggle(String host){
        String key=normalize(host);
        if(!paused.remove(key))paused.add(key);
    }

    void save(android.os.Bundle state){
        state.putStringArrayList("filter.paused",new ArrayList<>(paused));
        state.putInt("filter.count",blocked.get());
        state.putString("filter.page",page);
    }

    void restore(android.os.Bundle state){
        var sites=state.getStringArrayList("filter.paused");
        if(sites!=null)paused.addAll(sites);
        blocked.set(state.getInt("filter.count"));
        start(state.getString("filter.page",page));
    }

    boolean blockNavigation(String host){
        return matches(host,rules.getNow(Collections.emptySet()));
    }

    boolean blockRequest(String host){
        return matches(host,rules.join());
    }

    private boolean matches(String host,Set<String> list){
        String target=normalize(host);
        String current=page;
        if(target.isEmpty() || target.equals(current) || paused.contains(current))return false;
        if(list.contains(target))return true;
        for(String suffix=target;;){
            if(networks.contains(suffix))return true;
            int dot=suffix.indexOf('.');
            if(dot<0)return false;
            suffix=suffix.substring(dot+1);
        }
    }
}
