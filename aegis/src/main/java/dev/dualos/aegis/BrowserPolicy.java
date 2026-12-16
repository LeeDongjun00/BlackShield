package dev.dualos.aegis;

import android.net.Uri;
import java.util.*;

final class BrowserPolicy {
    private static final Set<String> trackers=Set.of("fbclid","gclid","dclid","msclkid","twclid","yclid","igshid","mc_cid","mc_eid","gbraid","wbraid");
    private static final Set<String> signatures=Set.of("signature","sig","x-amz-signature","x-goog-signature","policy","token","access_token","oauth_signature");

    static String clean(String url){
        int end=url.indexOf('#');
        if(end<0)end=url.length();
        int start=url.indexOf('?');
        if(start<0||start>=end)return url;
        List<String> keep=new ArrayList<>();
        boolean removed=false;
        for(String part:url.substring(start+1,end).split("&",-1)){
            String key=Uri.decode(part.split("=",2)[0]).toLowerCase(Locale.ROOT);
            if(signatures.contains(key))return url;
            if(key.startsWith("utm_")||trackers.contains(key))removed=true;
            else keep.add(part);
        }
        if(!removed)return url;
        return url.substring(0,start)+(keep.isEmpty()?"":"?"+String.join("&",keep))+url.substring(end);
    }

    static boolean ask(String from,String to,boolean gesture,boolean strong){
        return !BrowserFilter.normalize(from).equals(BrowserFilter.normalize(to)) && (strong||!gesture);
    }

    static Set<String> cookieNames(String header){
        Set<String> names=new LinkedHashSet<>();
        if(header!=null)for(String pair:header.split(";")){
            int eq=pair.indexOf('=');
            if(eq<1)continue;
            String key=pair.substring(0,eq).trim();
            if(key.matches("[a-zA-Z0-9!#$%&'*+.^_\u0060|~-]{1,256}"))names.add(key);
        }
        return names;
    }

    private String clicked;
    private long until;
    void clicked(String url,long now){clicked=url;until=now+10000;}
    boolean consume(String url,long now){
        boolean valid=clicked!=null && clicked.equals(url) && now<=until;
        clicked=null;
        return valid;
    }
}
