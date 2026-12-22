package dev.dualos.aegis;

import android.app.Activity;
import android.os.Bundle;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

final class BookDelivery {
    private String token="";
    private int request=1000;

    void restore(Bundle state){
        token=state.getString("bookName","");
        request=state.getInt("bookRequest",1000);
    }

    void save(Bundle state){
        state.putString("bookName",token);
        state.putInt("bookRequest",request);
    }

    static File pending(Vault vault,String name){
        if(!name.matches("pages-[-0-9]+[.]cbz"))throw new IllegalArgumentException();
        return new File(vault.context.getFilesDir(),name+".pending");
    }

    static void prepare(Vault vault,BookTransfer book,String id,List<JSONObject> pages,List<JSONObject> checked)throws Exception{
        JSONArray entries=new JSONArray();
        for(int i=0;i<pages.size();i++){
            JSONObject page=pages.get(i);
            entries.put(new JSONObject().put("index",page.getInt("index")).put("source",page.getString("sha"))
                .put("png",checked.get(i).getString("pngSha")));
        }
        JSONObject record=new JSONObject().put("id",id).put("entries",entries);
        Files.write(pending(vault,book.file.getName()).toPath(),record.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    void send(Activity activity,Vault vault){
        if(!token.isEmpty()||vault.readyBook==null)return;
        BookTransfer book=vault.readyBook;
        vault.readyBook=null;
        token=book.file.getName();
        request=request>=65000?1000:request+1;
        try{
            activity.startActivityForResult(book.intent(activity),request);
        }catch(RuntimeException failure){
            result(vault,request,Activity.RESULT_CANCELED);
        }
    }

    boolean result(Vault vault,int code,int status){
        if(code!=request||token.isEmpty())return false;
        String name=token;
        token="";
        vault.worker.execute(()->{
            try{vault.message=finish(vault,name,status==Activity.RESULT_OK);}
            catch(Exception e){vault.message="책 수신 후 이력 저장이 지연됐어요. 앱을 다시 열어 주세요.";}
            vault.notifyUi();
        });
        return true;
    }

    static void retry(Vault vault){
        vault.worker.execute(()->{
            File[] files=vault.context.getFilesDir().listFiles((dir,name)->name.matches("pages-[-0-9]+[.]cbz[.]received"));
            if(files==null)return;
            for(File file:files){
                try{record(vault,file);}
                catch(Exception e){vault.message="책 반출 이력을 복구하지 못했어요. 책장을 확인하세요.";vault.notifyUi();}
            }
        });
    }

    static String finish(Vault vault,String name,boolean received)throws Exception{
        File meta=pending(vault,name);
        try{
            if(!received){
                meta.delete();
                return "책 전송이 취소되었거나 받는 앱을 열 수 없어요.";
            }
            File confirmed=new File(vault.context.getFilesDir(),name+".received");
            Files.move(meta.toPath(),confirmed.toPath());
            record(vault,confirmed);
            return "만화카페 링크 책장에 저장됐어요.";
        }finally{
            new File(BookTransfer.directory(vault.context),name).delete();
        }
    }

    static void record(Vault vault,File meta)throws Exception{
            JSONObject record=new JSONObject(new String(Files.readAllBytes(meta.toPath()),java.nio.charset.StandardCharsets.UTF_8));
            JSONObject rec=vault.load(record.getString("id"));
            JSONArray entries=record.getJSONArray("entries");
            for(int i=0;i<entries.length();i++){
                JSONObject entry=entries.getJSONObject(i);
                JSONObject row=Vault.find(rec.getJSONArray("items"),entry.getInt("index"));
                if(!entry.getString("source").equals(row.getString("sha")))throw new IOException("이미지가 변경됐어요.");
                Vault.receipt(rec,row,entry.getString("png"));
            }
            vault.save(rec);
            meta.delete();
    }
}
