package dev.dualos.aegis;

import android.graphics.Bitmap;
import java.io.*;
import java.util.zip.*;
import org.json.JSONArray;

final class PageLoad {
    static void write(File file,int count)throws Exception{
        byte[][] pages=new byte[8][];
        Bitmap image=Bitmap.createBitmap(1200,1600,Bitmap.Config.ARGB_8888);
        try{
            for(int i=0;i<pages.length;i++){
                image.eraseColor(0xff223344+i*0x112211);
                ByteArrayOutputStream out=new ByteArrayOutputStream();
                if(!image.compress(Bitmap.CompressFormat.JPEG,88,out))throw new IOException("JPEG generation failed");
                pages[i]=out.toByteArray();
            }
        }finally{image.recycle();}
        try(var zip=new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(file)))){
            zip.setLevel(0);
            for(int i=0;i<count;i++){
                zip.putNextEntry(new ZipEntry("page"+i+".jpg"));
                zip.write(pages[i%pages.length]);zip.closeEntry();
            }
        }
    }
    static void check(JSONArray rows,int count)throws Exception{
        if(rows.length()!=count)throw new IOException("expected "+count+" entries");
        for(int i=0;i<count;i++){
            var row=rows.getJSONObject(i);
            if(!ComicPage.IMAGE.equals(row.optString("state"))||!row.optString("reason").contains("1200 × 1600"))
                throw new IOException("image "+i+" failed: "+row.optString("reason"));
        }
    }
}
