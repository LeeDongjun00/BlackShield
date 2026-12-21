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

    private String direct;
    private long deadline;
    private int redirects;
    void entered(String url,long now){
        direct=url;deadline=now+12000;redirects=0;clicked=null;
    }
    void endEntry(){direct=null;}
    boolean fromAddress(String url,boolean redirect,long now){
        if(direct==null||now>deadline||redirects>=6){endEntry();return false;}
        if(direct.equals(url)){redirects++;return true;}
        Uri source=Uri.parse(direct),target=Uri.parse(url);
        String a=BrowserFilter.normalize(source.getHost()),b=BrowserFilter.normalize(target.getHost());
        if(redirect&&"https".equalsIgnoreCase(target.getScheme())&&
            (source.getPort()<0?443:source.getPort())==(target.getPort()<0?443:target.getPort())&&
            (a.equals(b)||a.equals("www."+b)||b.equals("www."+a))){
            redirects++;return true;
        }
        endEntry();return false;
    }
    private String clicked;
    static Set<String> paths(String path){
        Set<String> result=new LinkedHashSet<>();
        result.add("/");
        if(path==null||!path.startsWith("/")||path.length()>1024||path.contains(";")||path.contains("\r")||path.contains("\n"))return result;
        result.add(path);
        for(int i=path.lastIndexOf('/');i>0&&result.size()<16;i=path.lastIndexOf('/',i-1)){
            result.add(path.substring(0,i));result.add(path.substring(0,i+1));
        }
        return result;
    }
    private long clickedAt;
    private int downloadRedirects;
    void clicked(String url,long now){
        clicked=url;clickedAt=now;downloadRedirects=0;
    }
    void cancelClick(){clicked=null;}
    private boolean liveClick(long now){
        return clicked!=null&&now>=clickedAt&&now-clickedAt<=(downloadRedirects==0?3000:10000);
    }
    boolean followRedirect(String url,long now){
        if(!liveClick(now)||downloadRedirects>=6){
            cancelClick();return false;
        }
        downloadRedirects++;
        clicked=url;
        return true;
    }
    boolean consume(String url,long now){
        boolean valid=liveClick(now)&&clicked.equals(url);
        clicked=null;
        return valid;
    }
}
