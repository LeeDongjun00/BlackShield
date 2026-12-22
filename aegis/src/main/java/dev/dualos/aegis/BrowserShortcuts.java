package dev.dualos.aegis;

import android.content.*;
import android.graphics.*;
import android.net.Uri;
import android.util.AtomicFile;
import java.io.*;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.*;

final class BrowserShortcuts {
    private final Context app;
    private final SharedPreferences visits;
    BrowserShortcuts(Context context){
        app=context.getApplicationContext();
        visits=app.getSharedPreferences("browser_origins",0);
    }
    boolean enabled(){return app.getSharedPreferences("browser",0).getBoolean("frequent",true);}
    void enabled(boolean on){
        app.getSharedPreferences("browser",0).edit().putBoolean("frequent",on).apply();
        if(!on)clear();
    }
    static String origin(URL url){
        return "https://"+url.getAuthority().toLowerCase(Locale.ROOT)+"/";
    }
    static boolean sameSite(String first,String last){
        try{return origin(Vault.address(first)).equals(origin(Vault.address(last)));}
        catch(IOException e){return false;}
    }
    void visit(String address){
        if(!enabled()||BrowserPrivacy.enabled(app)||address==null)return;
        try{
            String key=origin(Vault.address(address));
            int n=visits.getInt(key,0);
            var edit=visits.edit();
            if(n==0&&visits.getAll().size()>=48){
                var least=sorted();
                if(!least.isEmpty())edit.remove(least.get(least.size()-1));
            }
            edit.putInt(key,Math.min(100000,n+1)).apply();
        }catch(IOException ignored){}
    }
    private List<String> sorted(){
        var keys=new ArrayList<>(visits.getAll().keySet());
        keys.sort(Comparator.<String>comparingInt(k->visits.getInt(k,0)).reversed().thenComparing(k->k));
        return keys;
    }
    List<SavedSites.Site> frequent(List<SavedSites.Site> pinned){
        List<SavedSites.Site> result=new ArrayList<>();
        if(!enabled()||BrowserPrivacy.enabled(app))return result;
        Set<String> seen=new HashSet<>();
        for(var site:pinned)seen.add(origin(site.address()));
        for(String key:sorted()){
            if(visits.getInt(key,0)<2||seen.contains(key))continue;
            try{result.add(new SavedSites.Site(Vault.address(key),"",false));}catch(IOException ignored){}
            if(result.size()==8)break;
        }
        return result;
    }
    void forget(URL site){visits.edit().remove(origin(site)).apply();}
    void clear(){visits.edit().clear().apply();}
    private File file(String address){
        String key=Inspector.hex(Inspector.digest().digest(address.getBytes(StandardCharsets.UTF_8)));
        return new File(new File(app.getFilesDir(),"site-icons"),key+".png");
    }
    private static final android.util.LruCache<String,Bitmap> cache=new android.util.LruCache<>(32);
    private static final java.util.concurrent.ExecutorService loader=java.util.concurrent.Executors.newSingleThreadExecutor();
    private static final android.os.Handler main=new android.os.Handler(android.os.Looper.getMainLooper());
    private static final Map<String,Object> revisions=new WeakHashMap<>();
    private static synchronized Object revision(String key){
        return revisions.computeIfAbsent(key,k->new Object());
    }
    private static synchronized void invalidate(String key){
        cache.remove(key);
        revisions.remove(key);
    }
    private static synchronized void publish(String key,Object version,Bitmap image,java.util.function.Consumer<Bitmap> callback){
        if(version!=revision(key))return;
        if(image!=null)cache.put(key,image);
        callback.accept(image);
    }
    void reset(String address){
        new AtomicFile(file(address)).delete();
        invalidate(address);
    }
    void loadIcon(String address,java.util.function.Consumer<Bitmap> callback){
        Object version=revision(address);
        Bitmap hit=cache.get(address);
        if(hit!=null){main.post(()->publish(address,version,hit,callback));return;}
        loader.execute(()->{
            if(version!=revision(address))return;
            Bitmap bitmap=icon(address);
            main.post(()->publish(address,version,bitmap,callback));
        });
    }
    Bitmap icon(String address){
        File path=file(address);
        return path.isFile()?BitmapFactory.decodeFile(path.getPath()):null;
    }
    void setIcon(String address,Uri uri)throws IOException{
        if(uri==null||!"content".equals(uri.getScheme()))throw new IOException("이미지를 선택하세요.");
        setIcon(address,ImageDecoder.createSource(app.getContentResolver(),uri));
    }
    void setIcon(String address,ImageDecoder.Source input)throws IOException{
        Bitmap source=ImageDecoder.decodeBitmap(input,(decoder,info,s)->{
            int w=info.getSize().getWidth(),h=info.getSize().getHeight();
            int side=Math.min(w,h),longer=Math.max(w,h);
            if(info.isAnimated()||side<=0||longer>16384||(long)w*h>64000000L||longer>side*16)
                throw new IllegalArgumentException("다른 정지 이미지를 선택하세요.");
            decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
            if(side>160)decoder.setTargetSize(160*w/side,160*h/side);
            decoder.setOnPartialImageListener(e->false);
        });
        Bitmap icon=Bitmap.createBitmap(160,160,Bitmap.Config.ARGB_8888);
        try{
            int w=source.getWidth(),h=source.getHeight(),size=Math.min(w,h);
            new Canvas(icon).drawBitmap(source,new Rect((w-size)/2,(h-size)/2,(w-size)/2+size,(h-size)/2+size),
                new Rect(0,0,160,160),new Paint(Paint.FILTER_BITMAP_FLAG));
            AtomicFile target=new AtomicFile(file(address));
            FileOutputStream out=target.startWrite();
            try{
                if(!icon.compress(Bitmap.CompressFormat.PNG,100,out))throw new IOException("아이콘 저장 실패");
                target.finishWrite(out);
            invalidate(address);
            }catch(IOException|RuntimeException e){target.failWrite(out);throw e;}
        }finally{source.recycle();icon.recycle();}
    }
}
