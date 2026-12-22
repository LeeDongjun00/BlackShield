package dev.dualos.aegis;

import android.content.*;
import android.content.pm.PackageManager;
import androidx.core.content.FileProvider;
import java.io.*;
import java.security.DigestOutputStream;
import java.util.List;
import java.util.zip.*;
import org.json.JSONObject;

final class BookTransfer {
    static final String TARGET="kr.smile.cartoon.link";
    final File file;
    final String hash,title;
    final int count;
    private BookTransfer(File file,String hash,String title,int count){
        this.file=file;this.hash=hash;this.title=title;this.count=count;
    }
    static boolean available(Context c){
        return c.getPackageManager().checkSignatures(c.getPackageName(),TARGET)==PackageManager.SIGNATURE_MATCH;
    }
    static File directory(Context c){return new File(c.getCacheDir(),"outgoing-books");}
    static BookTransfer pack(Context c,File stage,List<JSONObject> checked,String title,PngBatch.Progress progress)throws Exception{
        File dir=directory(c);
        if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException("전송 공간 오류");
        File[] old=dir.listFiles((d,n)->n.startsWith("pages-")&&n.endsWith(".cbz"));
        if(old!=null)for(File f:old)if(f.lastModified()<System.currentTimeMillis()-86400000L)f.delete();
        File[] stale=c.getFilesDir().listFiles((d,n)->n.matches("pages-[-0-9]+[.]cbz[.]pending"));
        if(stale!=null)for(File f:stale)if(f.lastModified()<System.currentTimeMillis()-86400000L)f.delete();
        File file=File.createTempFile("pages-",".cbz",dir);
        var digest=Inspector.digest();
        try{
            try(var out=new ZipOutputStream(new DigestOutputStream(new BufferedOutputStream(new FileOutputStream(file)),digest))){
                out.setLevel(Deflater.NO_COMPRESSION);
                int n=0;
                for(JSONObject row:checked){
                    if(!progress.update("한 권으로 묶는 중",n,checked.size()))throw new IOException("전송 중지");
                    ZipEntry entry=new ZipEntry(PngBatch.filename(++n,checked.size()));
                    entry.setTime(946684800000L);
                    out.putNextEntry(entry);PngBatch.copyPage(stage,row,out);out.closeEntry();
                }
            }
            progress.update("책 준비 완료",checked.size(),checked.size());
            return new BookTransfer(file,Inspector.hex(digest.digest()),title,checked.size());
        }catch(Exception failure){file.delete();throw failure;}
    }
    Intent intent(Context c){
        if(!available(c))throw new ActivityNotFoundException();
        var uri=FileProvider.getUriForFile(c,c.getPackageName()+".books",file);
        return new Intent("kr.smile.cartoon.IMPORT_CBZ").setClassName(TARGET,"kr.smile.cartoon.Main")
            .setDataAndType(uri,"application/vnd.comicbook+zip")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            .putExtra("title",title).putExtra("pages",count).putExtra("digest",hash);
    }
}
