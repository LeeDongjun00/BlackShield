package dev.dualos.aegis;

import android.content.Context;
import android.util.AtomicFile;
import java.io.*;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.net.ssl.HttpsURLConnection;

final class AdUpdates {
    private static final AtomicBoolean busy=new AtomicBoolean();
    private static volatile Set<String> extra=Collections.emptySet();
    static boolean contains(String host){return extra.contains(host);}
    static Set<String> parse(byte[] bytes)throws IOException{
        Set<String> names=new HashSet<>();
        for(String line:new String(bytes,StandardCharsets.UTF_8).split("\n")){
            if(!line.startsWith("127.0.0.1 "))continue;
            String name=BrowserFilter.normalize(line.substring(10).trim());
            if(name.length()<=253&&name.matches("[a-z0-9-]+(\\.[a-z0-9-]+)+"))names.add(name);
        }
        if(names.size()<1000||!names.contains("doubleclick.net"))throw new IOException("차단 목록 형식 오류");
        return names;
    }
    static void start(Context context){
        var prefs=context.getSharedPreferences("browser",0);
        if(!prefs.getBoolean("updates",false)){extra=Collections.emptySet();return;}
        if(!busy.compareAndSet(false,true))return;
        CompletableFuture.runAsync(()->{
            try{
                var cache=new AtomicFile(new File(context.getNoBackupFilesDir(),"adaway.hosts"));
                if(extra.isEmpty()&&cache.getBaseFile().exists()){
                    try{
                        var restored=parse(cache.readFully());
                        if(prefs.getBoolean("updates",false))extra=restored;
                    }catch(IOException ignored){}
                }
                long now=System.currentTimeMillis();
                if(now-prefs.getLong("lastAttempt",0)<(extra.isEmpty()?3600000L:604800000L))return;
                prefs.edit().putLong("lastAttempt",now).apply();
                var connection=(HttpsURLConnection)new URL("https://raw.githubusercontent.com/AdAway/adaway.github.io/master/hosts.txt").openConnection();
                connection.setInstanceFollowRedirects(false);
                connection.setConnectTimeout(8000);connection.setReadTimeout(10000);
                try{
                    if(connection.getResponseCode()!=200)return;
                    ByteArrayOutputStream body=new ByteArrayOutputStream();
                    try(InputStream in=connection.getInputStream()){Inspector.copy(in,body,2L*Inspector.MIB);}
                    Set<String> fresh=parse(body.toByteArray());
                    if(!prefs.getBoolean("updates",false))return;
                    FileOutputStream out=cache.startWrite();
                    try{body.writeTo(out);cache.finishWrite(out);}
                    catch(IOException e){cache.failWrite(out);throw e;}
                    extra=fresh;
                }finally{connection.disconnect();}
            }catch(IOException error){android.util.Log.w("AdUpdates","Update unavailable");}
            finally{busy.set(false);}
        });
    }
}
