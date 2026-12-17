package dev.dualos.aegis;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;
import javax.net.ssl.HttpsURLConnection;
import org.json.*;

final class SecureDns {
    private static final Pattern DOMAIN=Pattern.compile("(?i)(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z][a-z0-9-]{1,62}");
    static boolean domain(String host){
        return host.length()<=253&&DOMAIN.matcher(host).matches();
    }
    static InetAddress publicAddress(String ip)throws IOException{
        if(!ip.matches("(?:[0-9]{1,3}\\.){3}[0-9]{1,3}"))throw new IOException();
        byte[] address=new byte[4];
        int i=0;
        for(String part:ip.split("\\.")){
            int v=Integer.parseInt(part);
            if(v>255)throw new IOException();
            address[i++]=(byte)v;
        }
        InetAddress result=InetAddress.getByAddress(address);
        int a=address[0]&255,b=address[1]&255,c=address[2]&255;
        if(result.isLoopbackAddress()||result.isLinkLocalAddress()||result.isSiteLocalAddress()
                ||a==0||a>=224||a==100&&b>=64&&b<=127||a==198&&(b==18||b==19)
                ||a==192&&(b==0&&(c==0||c==2)||b==88&&c==99)
                ||a==198&&b==51&&c==100||a==203&&b==0&&c==113)throw new IOException();
        return result;
    }
    static java.util.List<InetAddress> lookup(String host)throws IOException{
        if(!domain(host))throw new IOException();
        var url=new URL("https://cloudflare-dns.com/dns-query?name="+host+"&type=A");
        HttpsURLConnection c=(HttpsURLConnection)url.openConnection(Proxy.NO_PROXY);
        c.setInstanceFollowRedirects(false);
        c.setConnectTimeout(5000);c.setReadTimeout(6000);
        c.setUseCaches(false);
        c.setRequestProperty("Accept","application/dns-json");
        try{
            if(c.getResponseCode()!=200)throw new IOException();
            try(InputStream input=c.getInputStream()){
                ByteArrayOutputStream data=new ByteArrayOutputStream();
                byte[] block=new byte[2048];
                for(int n;(n=input.read(block))!=-1;){
                    if(data.size()+n>65536)throw new IOException();
                    data.write(block,0,n);
                }
                JSONObject json=new JSONObject(data.toString(StandardCharsets.UTF_8.name()));
                if(json.getInt("Status")!=0)throw new IOException();
                JSONArray answers=json.getJSONArray("Answer");
                var addresses=new java.util.ArrayList<InetAddress>();
                for(int i=0;i<answers.length();i++){
                    JSONObject entry=answers.getJSONObject(i);
                    if(entry.getInt("type")==1){
                        InetAddress address=publicAddress(entry.getString("data"));
                        if(!addresses.contains(address))addresses.add(address);
                    }
                }
                if(addresses.isEmpty())throw new UnknownHostException();
                return addresses;
            }
        }catch(JSONException e){throw new IOException(e);}
        finally{c.disconnect();}
    }
}
