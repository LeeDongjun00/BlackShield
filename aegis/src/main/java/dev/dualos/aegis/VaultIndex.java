package dev.dualos.aegis;

import android.database.sqlite.SQLiteDatabase;
import java.io.File;
import java.util.*;
import org.json.JSONObject;

final class VaultIndex {
    static final int LIMIT=30;
    record Row(String id,String name,long size,String status){}
    record Page(List<Row> rows,int total,int offset){}
    private final Vault vault;
    private final File database;
    private long indexed=-1;
    private final Set<String> dirty=new HashSet<>();

    VaultIndex(Vault vault){
        this.vault=vault;
        database=new File(vault.root,"summary.db");
    }
    void changed(String id){synchronized(dirty){dirty.add(id);}}
    private void sync(SQLiteDatabase db)throws Exception{
        long revision=vault.revision.get();
        if(indexed==revision)return;
        Set<String> changes;
        synchronized(dirty){changes=new HashSet<>(dirty);dirty.clear();}
        db.beginTransaction();
        try{
            db.execSQL("CREATE TABLE IF NOT EXISTS reports(id TEXT PRIMARY KEY,name TEXT,bytes INTEGER,state TEXT,stamp INTEGER,len INTEGER,mtime INTEGER)");
            if(indexed<0){
                Map<String,File> files=new HashMap<>();
                for(File f:vault.notes())files.put(f.getName().replace(".json",""),f);
                try(var c=db.rawQuery("SELECT id,len,mtime FROM reports",null)){
                    while(c.moveToNext()){
                        String id=c.getString(0);
                        File f=files.get(id);
                        if(f==null)changes.add(id);
                        else if(f.length()==c.getLong(1)&&f.lastModified()==c.getLong(2))files.remove(id);
                    }
                }
                changes.addAll(files.keySet());
            }
            for(String id:changes){
                File f=new File(vault.root,id+".json");
                long len=f.length(),mtime=f.lastModified();
                JSONObject r;
                try{r=vault.load(id);}
                catch(Exception missing){db.delete("reports","id=?",new String[]{id});continue;}
                db.execSQL("INSERT OR REPLACE INTO reports VALUES(?,?,?,?,?,?,?)",
                    new Object[]{id,r.optString("name"),r.optLong("bytes"),MainActivity.status(r),r.optLong("time"),len,mtime});
            }
            db.setTransactionSuccessful();
        }finally{db.endTransaction();}
        indexed=revision;
    }
    synchronized Page page(String query,String state,boolean largest,int start)throws Exception{
        if(!database.exists())indexed=-1;
        try(SQLiteDatabase db=SQLiteDatabase.openOrCreateDatabase(database,null)){
            sync(db);
            String where=" FROM reports WHERE instr(lower(name),lower(?))>0 AND (?='전체' OR state=?)";
            String[] args={query,state,state};
            int total;
            try(var c=db.rawQuery("SELECT count(*)"+where,args)){c.moveToFirst();total=c.getInt(0);}
            int offset=Math.max(0,Math.min(start,(total-1)/LIMIT*LIMIT));
            String order=largest?"bytes DESC,stamp DESC":"stamp DESC";
            List<Row> rows=new ArrayList<>();
            try(var c=db.rawQuery("SELECT id,name,bytes,state"+where+" ORDER BY "+order+",id LIMIT "+LIMIT+" OFFSET "+offset,args)){
                while(c.moveToNext())rows.add(new Row(c.getString(0),c.getString(1),c.getLong(2),c.getString(3)));
            }
            return new Page(rows,total,offset);
        }catch(Exception e){indexed=-1;throw e;}
    }
}
