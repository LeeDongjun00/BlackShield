package dev.dualos.aegis;

import android.content.*;
import android.graphics.*;
import android.net.Uri;
import android.provider.MediaStore;
import static android.provider.MediaStore.MediaColumns.*;
import java.io.*;
import java.util.*;
import org.json.*;

final class PngBatch {
    interface Progress {boolean update(String phase,int done,int total);}
    private final Vault vault;
    private final ContentResolver resolver;
    private final JSONObject rec;
    private final List<JSONObject> pages;
    private final String folder;
    private final Map<String,Uri> existing=new HashMap<>();
    private static final Uri ALBUM=MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY);

    static List<JSONObject> images(JSONArray items){
        List<JSONObject> result=new ArrayList<>();
        for(int i=0;i<items.length();i++){
            JSONObject row=items.optJSONObject(i);
            if(row!=null&&ComicPage.IMAGE.equals(row.optString("state")))result.add(row);
        }
        return result;
    }
    static String folder(String name){
        String base=Inspector.clean(name).replaceFirst("\\.[^.]*$","")
            .replaceAll("[^\\p{L}\\p{N} _()-]","_").trim();
        if(base.length()>52)base=base.substring(0,52).trim();
        return "Pictures/BlackShield/"+(base.isEmpty()?"Images":base)+"/";
    }
    static String filename(int position,int total){
        return String.format(Locale.ROOT,total>=1000?"%04d.png":"%03d.png",position);
    }
    PngBatch(Vault vault,String id)throws Exception{
        this.vault=vault;resolver=vault.context.getContentResolver();rec=vault.load(id);
        if(rec.has("error")||!id.equals(rec.getString("id")))throw new IOException("검사를 먼저 완료하세요.");
        WatchList.apply(rec,vault.watch.entries());
        pages=images(rec.getJSONArray("items"));
        folder=folder(rec.getString("name"));
    }
    private void readAlbum(){
        try(var c=resolver.query(ALBUM,new String[]{_ID,DISPLAY_NAME},RELATIVE_PATH+"=? AND "+IS_PENDING+"=0",new String[]{folder},null)){
            if(c!=null)while(c.moveToNext())existing.put(c.getString(1),ContentUris.withAppendedId(ALBUM,c.getLong(0)));
        }
    }
    private boolean matches(Uri uri,String hash){
        if(uri==null||hash.isEmpty())return false;
        try(InputStream in=resolver.openInputStream(uri)){
            return in!=null&&hash.equals(Inspector.copy(in,null,64L*Inspector.MIB));
        }catch(IOException|RuntimeException unavailable){return false;}
    }
    private String name(JSONObject row){return filename(pages.indexOf(row)+1,pages.size());}
    private boolean alreadySaved(JSONObject row){
        String path=row.optString("albumUri");
        Uri uri=path.isEmpty()?null:Uri.parse(path);
        return uri!=null&&existing.containsValue(uri)&&matches(uri,row.optString("albumHash"));
    }
    static void verify(JSONObject original,JSONObject fresh,long length,Set<String> blocked)throws Exception{
        if(!ComicPage.IMAGE.equals(original.getString("state"))||!ComicPage.IMAGE.equals(fresh.getString("state"))
            ||original.getInt("index")!=fresh.getInt("index")||original.getLong("size")!=fresh.getLong("size")
            ||!original.getString("sha").equals(fresh.getString("sha"))||!original.getString("name").equals(fresh.getString("name"))
            ||!original.optString("parentSha").equals(fresh.optString("parentSha")))throw new IOException("이미지 재검증 실패");
        long size=fresh.getLong("pngBytes"),offset=fresh.getLong("pngOffset");
        String hash=fresh.getString("pngSha");
        if(offset<0||size<20||size>64L*Inspector.MIB||offset>length-size||blocked.contains(hash)||Inspector.deny(hash)!=null)
            throw new IOException("PNG 검증 실패");
    }
    private JSONArray prepare(List<JSONObject> selected,File stage,Progress progress)throws Exception{
        int[] indices=selected.stream().mapToInt(r->r.optInt("index")).toArray();
        JSONObject report=vault.inspect(rec.getString("id"),rec.getString("name"),rec.optString("ref"),-2,stage,indices,
            new IPageProgress.Stub(){
                public boolean converted(int done){return progress.update("PNG 변환",done,indices.length);}
            });
        if(report.has("error"))throw new IOException(report.optString("error"));
        if(!rec.getString("sha").equals(report.getString("sha")))throw new IOException("원본 지문 불일치");
        Set<String> blocked=vault.watch.entries();
        WatchList.apply(report,blocked);
        JSONArray fresh=report.getJSONArray("items");
        for(JSONObject row:selected)verify(row,Vault.find(fresh,row.getInt("index")),stage.length(),blocked);
        return fresh;
    }
    static void copyPage(File stage,JSONObject fresh,OutputStream output)throws Exception{
        try(FileInputStream file=new FileInputStream(stage)){
            file.getChannel().position(fresh.getLong("pngOffset"));
            long remaining=fresh.getLong("pngBytes");
            byte[] buffer=new byte[65536];var digest=Inspector.digest();
            while(remaining>0){
                int n=file.read(buffer,0,(int)Math.min(buffer.length,remaining));
                if(n<0)throw new EOFException("PNG 임시 파일 오류");
                digest.update(buffer,0,n);if(output!=null)output.write(buffer,0,n);remaining-=n;
            }
            if(!Inspector.hex(digest.digest()).equals(fresh.getString("pngSha")))throw new IOException("PNG 지문 불일치");
        }
    }
    private Uri publish(String name,File stage,JSONObject fresh)throws Exception{
        copyPage(stage,fresh,null);
        ContentValues values=new ContentValues();
        values.put(DISPLAY_NAME,name);values.put(RELATIVE_PATH,folder);
        values.put(MIME_TYPE,"image/png");values.put(IS_PENDING,1);
        Uri uri=resolver.insert(ALBUM,values);
        if(uri==null)throw new IOException("사진 저장 공간을 확인하세요.");
        boolean finished=false;
        try{
            try(OutputStream out=resolver.openOutputStream(uri,"w")){
                if(out==null)throw new IOException("사진 저장 실패");
                copyPage(stage,fresh,out);
            }
            if(!matches(uri,fresh.getString("pngSha")))throw new IOException("저장한 PNG 지문 불일치");
            values.clear();values.put(IS_PENDING,0);
            if(resolver.update(uri,values,null,null)!=1)throw new IOException("갤러리 등록 실패");
            finished=true;return uri;
        }finally{if(!finished)resolver.delete(uri,null,null);}
    }
    Bitmap preview(int index)throws Exception{
        JSONObject row=Vault.find(rec.getJSONArray("items"),index);
        if(!pages.contains(row))throw new IOException("미리볼 수 없는 항목입니다.");
        File stage=File.createTempFile("preview-",".tmp",vault.root);
        try{
            JSONObject fresh=Vault.find(prepare(List.of(row),stage,(p,n,t)->true),index);
            copyPage(stage,fresh,null);
            try(DataInputStream input=new DataInputStream(new FileInputStream(stage))){
                byte[] header=new byte[24];input.readFully(header);
                if(!"png".equals(ComicPage.signature(header)))throw new IOException("PNG 헤더 오류");
            }
            BitmapFactory.Options options=new BitmapFactory.Options();
            options.inJustDecodeBounds=true;BitmapFactory.decodeFile(stage.getPath(),options);
            if(options.outWidth<1||options.outHeight<1||(long)options.outWidth*options.outHeight>ComicPage.MAX_PIXELS)
                throw new IOException("미리보기 크기 오류");
            options.inJustDecodeBounds=false;options.inSampleSize=1;
            while(Math.max(options.outWidth,options.outHeight)/options.inSampleSize>1536)options.inSampleSize*=2;
            Bitmap bitmap=BitmapFactory.decodeFile(stage.getPath(),options);
            if(bitmap==null)throw new IOException("미리보기 실패");
            return bitmap;
        }finally{stage.delete();}
    }
    BookTransfer book(Progress progress)throws Exception{
        if(pages.isEmpty()||pages.size()>2048)throw new IOException("보낼 이미지가 없습니다.");
        File stage=File.createTempFile("book-",".tmp",vault.root);
        try{
            JSONArray fresh=prepare(pages,stage,progress);
            List<JSONObject> checked=new ArrayList<>();
            for(JSONObject row:pages)checked.add(Vault.find(fresh,row.getInt("index")));
            String title=folder.substring("Pictures/BlackShield/".length(),folder.length()-1);
            BookTransfer book=BookTransfer.pack(vault.context,stage,checked,title,progress);
            try{
                for(int i=0;i<pages.size();i++)Vault.receipt(rec,pages.get(i),checked.get(i).getString("pngSha"));
                vault.save(rec);
                return book;
            }catch(Exception failure){book.file.delete();throw failure;}
        }finally{stage.delete();}
    }
    String save(int[] indices,Progress progress)throws Exception{
        Set<Integer> wanted=new HashSet<>();
        for(int i:indices)wanted.add(i);
        List<JSONObject> selected=new ArrayList<>();
        for(JSONObject page:pages)if(wanted.remove(page.getInt("index")))selected.add(page);
        if(!wanted.isEmpty()||selected.isEmpty())throw new IOException("이미지 목록이 변경됐어요. 다시 선택하세요.");
        if(!progress.update("기존 이미지 확인",0,selected.size()))throw new IOException("저장 중지");
        readAlbum();
        int total=selected.size(),saved=0,skipped=0,checked=0;
        for(Iterator<JSONObject> it=selected.iterator();it.hasNext();){
            JSONObject row=it.next();
            if(!progress.update("기존 이미지 확인",++checked,total))throw new IOException("저장 중지");
            if(alreadySaved(row)){it.remove();skipped++;}
        }
        if(selected.isEmpty())return "이미 저장된 이미지 "+skipped+"장 · "+folder;
        File stage=File.createTempFile("pages-",".tmp",vault.root);
        try{
            if(!progress.update("PNG 변환",0,selected.size()))throw new IOException("저장 중지");
            JSONArray fresh=prepare(selected,stage,progress);
            for(JSONObject row:selected){
                if(!progress.update("갤러리 저장",saved+skipped,total))throw new IOException("저장 중지");
                JSONObject current=Vault.find(fresh,row.getInt("index"));
                String hash=current.getString("pngSha"),name=name(row);
                Uri uri=existing.get(name);
                if(matches(uri,hash))skipped++;
                else {uri=publish(name,stage,current);saved++;}
                row.put("albumUri",uri.toString()).put("albumHash",hash);
                Vault.receipt(rec,row,hash);
                vault.save(rec);
            }
            progress.update("갤러리 저장",total,total);
            return "PNG "+saved+"장 저장"+(skipped>0?" · 중복 "+skipped+"장 건너뜀":"")+"\n"+folder;
        }catch(Exception e){
            throw new IOException("저장 "+saved+"장 · 중복 "+skipped+"장 · 남은 "+(total-saved-skipped)+"장\n"+
                (e.getMessage()==null?"저장 공간을 확인하세요.":e.getMessage()),e);
        }finally{stage.delete();}
    }
}
