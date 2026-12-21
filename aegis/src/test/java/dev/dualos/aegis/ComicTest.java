package dev.dualos.aegis;

import android.net.Uri;
import android.view.View;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ExecutionException;
import java.util.zip.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.shadows.ShadowContentResolver;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class) @Config(sdk=35)
public class ComicTest {
    @Test public void fullResolutionLoad()throws Exception{
        for(int count:new int[]{100,500,1000}){
            File file=dir.newFile();
            PageLoad.write(file,count);
            long start=System.nanoTime();
            try(var in=new FileInputStream(file)){
                var rows=Inspector.scan(in,"pages.cbz","",-2,null).getJSONArray("items");
                PageLoad.check(rows,count);
            }
            System.out.println("LOAD pages="+count+" bytes="+file.length()+" ms="+((System.nanoTime()-start)/1000000));
        }
    }
    @Rule public org.junit.rules.TemporaryFolder dir=new org.junit.rules.TemporaryFolder();
    static byte[] picture(String format)throws Exception{
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        Bitmap image=Bitmap.createBitmap(8,6,Bitmap.Config.ARGB_8888);
        image.eraseColor(0xff123456);
        assertTrue(image.compress(format.equals("png")?Bitmap.CompressFormat.PNG:Bitmap.CompressFormat.JPEG,95,out));
        image.recycle();return out.toByteArray();
    }
    static byte[] zip(Object... pairs)throws Exception{
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        try(ZipOutputStream z=new ZipOutputStream(out)){
            for(int i=0;i<pairs.length;i+=2){
                z.putNextEntry(new ZipEntry((String)pairs[i]));z.write((byte[])pairs[i+1]);z.closeEntry();
            }
        }
        return out.toByteArray();
    }
    JSONArray scan(byte[] data,String name,int member,OutputStream out)throws Exception{
        File file=dir.newFile();java.nio.file.Files.write(file.toPath(),data);
        try(FileInputStream in=new FileInputStream(file)){return Inspector.scan(in,name,"",member,out).getJSONArray("items");}
    }
    JSONObject first(byte[] data,String name)throws Exception{return scan(data,name,-2,null).getJSONObject(0);}
    @Test public void largePageArchiveAndSelectedExport()throws Exception{
        var bitmap=Bitmap.createBitmap(1200,1600,Bitmap.Config.ARGB_8888);
        bitmap.eraseColor(0xff405060);
        var image=new ByteArrayOutputStream();
        assertTrue(bitmap.compress(Bitmap.CompressFormat.JPEG,88,image));bitmap.recycle();
        byte[] jpg=image.toByteArray();Object[] entries=new Object[32];
        for(int i=0;i<16;i++){entries[2*i]=i+".jpg";entries[2*i+1]=jpg;}
        var out=new ByteArrayOutputStream();
        var rows=scan(zip(entries),"pages.cbz",15,out);
        assertEquals(16,rows.length());
        for(int n=0;n<16;n++)assertEquals(ComicPage.IMAGE,rows.getJSONObject(n).getString("state"));
        assertEquals(Inspector.hex(Inspector.digest().digest(out.toByteArray())),rows.getJSONObject(15).getString("pngSha"));
    }
    @Test public void stagesSeventyTwoOf188InOnePass()throws Exception{
        Object[] entries=new Object[376];int[] picks=new int[72];
        for(int i=0;i<188;i++){
            entries[i*2]="page"+i+".jpg";entries[i*2+1]=picture("jpg");
            if(i<72)picks[i]=i*2;
        }
        File stage=dir.newFile();List<Integer> counts=new ArrayList<>();
        JSONArray rows;
        try(var out=new FileOutputStream(stage)){
            rows=scan(zip(entries),"album.zip",-2,new PageStage(out,picks,new IPageProgress.Stub(){
                public boolean converted(int n){counts.add(n);return true;}
            }));
        }
        assertEquals(188,rows.length());assertEquals(72,counts.size());assertEquals(72,(int)counts.get(71));
        long offset=0;
        for(int i=0;i<188;i++){
            JSONObject row=rows.getJSONObject(i);
            if(i>=144||i%2==1){assertFalse(row.has("pngSha"));continue;}
            assertEquals(offset,row.getLong("pngOffset"));
            PngBatch.verify(row,row,stage.length(),Collections.emptySet());
            PngBatch.copyPage(stage,row,null);offset+=row.getLong("pngBytes");
        }
        assertEquals(offset,stage.length());
        var row=rows.getJSONObject(0);
        assertThrows(IOException.class,()->PngBatch.verify(row,row,stage.length(),Set.of(row.getString("pngSha"))));
        try(var file=new RandomAccessFile(stage,"rw")){file.write(0);}
        assertThrows(IOException.class,()->PngBatch.copyPage(stage,row,null));
        assertFalse(PngBatch.folder("../../unsafe.zip").contains(".."));
    }
    @Test public void singleAndMixed()throws Exception{
        byte[] png=picture("png"),jpg=picture("jpg");
        assertEquals(ComicPage.IMAGE,first(png,"1.PNG").getString("state"));
        assertEquals(ComicPage.IMAGE,first(jpg,"1.jpg").getString("state"));
        JSONArray rows=scan(zip("a.jpeg",jpg,"b.png",png,"f.png","MZtest".getBytes(),"x.exe.jpg",jpg,
            "a.jpg",png,"page.png",Arrays.copyOf(png,png.length+1),"short.jpg",Arrays.copyOf(jpg,jpg.length-2),
            "x.pdf","%PDF-1.7 /JavaScript".getBytes()),"book.cbz",-2,null);
        assertEquals(8,rows.length());
        for(int i=0;i<8;i++)assertEquals(i<2?ComicPage.IMAGE:Inspector.HOLD,rows.getJSONObject(i).getString("state"));
        assertTrue(rows.getJSONObject(7).getString("reason").contains("스크립트"));
    }
    @Test public void pdfSignalsNeverGrantExport()throws Exception{
        String pdf="%PDF-1.7\n /Java#53cript /J#53 /Embedded#46ile /ObjStm /Encrypt /OpenAction";
        JSONObject row=first(pdf.getBytes(),"book.pdf");
        for(String s:new String[]{"스크립트","첨부","압축","암호화","자동 동작"})assertTrue(row.getString("reason").contains(s));
        assertEquals(Inspector.HOLD,row.getString("state"));
        assertEquals(Inspector.HOLD,first("%PDF-1.3\n%%EOF".getBytes(),"a.pdf").getString("state"));
        assertEquals(Inspector.HOLD,first(Samples.rom(),"fake.pdf").getString("state"));
    }
    @Test public void nestedBoundaries()throws Exception{
        byte[] png=picture("png"),nested=zip("a.png",png,"book.zip",zip("too-deep.png",png));
        byte[] outer=zip("1.cbz",nested,"a.png",png);
        JSONArray rows=scan(outer,"book.zip",-2,null);
        assertEquals(4,rows.length());assertEquals(Inspector.HOLD,rows.getJSONObject(0).getString("state"));
        JSONObject child=rows.getJSONObject(1);
        assertEquals(ComicPage.IMAGE,child.getString("state"));
        assertTrue(rows.getJSONObject(2).getString("reason").contains("깊이"));
        assertNotEquals(child.getInt("index"),rows.getJSONObject(3).getInt("index"));
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        scan(outer,"book.zip",child.getInt("index"),out);
        assertEquals(8,BitmapFactory.decodeByteArray(out.toByteArray(),0,out.size()).getWidth());
        WatchList.apply(new JSONObject().put("items",rows),Set.of(child.getString("parentSha")));
        assertEquals(Inspector.BLOCK,child.getString("state"));
        assertThrows(IOException.class,()->first(zip("a.zip",zip("../bad.png",png)),"a.cbz"));
        assertThrows(IOException.class,()->first(zip("a.zip",Arrays.copyOf(nested,nested.length-8)),"a.cbz"));
        assertThrows(IOException.class,()->first(zip("big.txt",new byte[4*1024*1024]),"b.zip"));
    }
    @Test public void cumulativeEntriesAndReportDigest()throws Exception{
        Object[] pairs=new Object[2048*2];
        for(int i=0;i<2048;i++){pairs[2*i]=i+".jpg";pairs[2*i+1]=new byte[0];}
        assertThrows(IOException.class,()->first(zip("inner.zip",zip(pairs)),"o.cbz"));
        File f=dir.newFile();
        try(RandomAccessFile file=new RandomAccessFile(f,"rw")){
            file.setLength(300000);
            String ref=ReportTransport.pack(new JSONObject().put("test","a".repeat(80000)),file.getChannel());
            assertTrue(ref.length()<256);assertTrue(file.length()<90000);
            file.seek(5);file.write(1);assertThrows(IOException.class,()->ReportTransport.unpack(ref,f));
        }
    }
    @Test public void thousandPagesReopenAndNavigate()throws Exception{
        byte[] png=picture("png");Object[] pairs=new Object[2000];
        for(int i=0;i<1000;i++){pairs[2*i]="page"+i+".png";pairs[2*i+1]=png;}
        byte[] book=zip(pairs);
        VaultFlowTest flow=new VaultFlowTest();flow.setup();
        try{
            Vault vault=flow.vault;
            flow.run(()->vault.receive(new ByteArrayInputStream(book),"book.cbz","local",book.length));
            JSONObject rec=vault.load(vault.lastId);
            assertFalse(rec.optString("error"),rec.has("error"));
            JSONArray rows=rec.getJSONArray("items");assertEquals(1000,rows.length());
            for(int i=0;i<1000;i++)assertEquals(ComicPage.IMAGE,rows.getJSONObject(i).getString("state"));
            MainActivity a=Robolectric.buildActivity(MainActivity.class).setup().get();
            a.go("vault",vault.lastId);
            View root=a.getWindow().getDecorView();
            InterfaceTest ui=new InterfaceTest();
            assertNotNull(ui.find(root,"page0.png"));assertNull(ui.find(root,"page30.png"));
            ((View)ui.find(root,"다음").getParent()).performClick();
            assertNotNull(ui.find(root,"page30.png"));assertNull(ui.find(root,"page0.png"));
        }finally{flow.close();}
    }
    @Test public void rejectsDamagedDirectoryAndEncryptedFlag()throws Exception{
        byte[] raw=zip("p.png",picture("png"));
        int offset=java.nio.ByteBuffer.wrap(raw).order(java.nio.ByteOrder.LITTLE_ENDIAN).getInt(raw.length-6);
        for(int i:new int[]{offset,offset+46,offset+16,offset+42,6}){
            byte[] corrupt=raw.clone();corrupt[i]^=1;
            assertThrows(IOException.class,()->first(corrupt,"f.cbz"));
            assertThrows(IOException.class,()->first(zip("i.cbz",corrupt),"o.zip"));
        }
    }
    @Test public void exportSelectedAndRejectChangedContent()throws Exception{
        byte[] data=zip("page.jpg",picture("jpg"),"fake.jpg","MZ".getBytes());
        VaultFlowTest flow=new VaultFlowTest();flow.setup();
        try{
            Vault v=flow.vault;
            flow.run(()->v.receive(new ByteArrayInputStream(data),"comic.cbz","local",data.length));
            String id=v.lastId;
            ShadowContentResolver resolver=Shadow.extract(v.context.getContentResolver());
            Uri uri=Uri.parse("content://test/page.png");
            ByteArrayOutputStream out=new ByteArrayOutputStream();
            resolver.registerOutputStream(uri,out);
            resolver.registerInputStream(uri,new ByteArrayInputStream(new byte[0]));
            assertThrows(ExecutionException.class,()->flow.run(()->v.export(id,1,uri)));
            assertEquals(0,out.size());
            assertThrows(ExecutionException.class,()->flow.run(()->v.export(id,0,uri)));
            assertFalse(v.load(id).getJSONArray("items").getJSONObject(0).optBoolean("exported"));
            byte[] converted=out.toByteArray();
            assertTrue(ComicPage.valid("png",converted,converted.length));
            assertEquals(6,BitmapFactory.decodeByteArray(converted,0,converted.length).getHeight());
            out.reset();resolver.registerInputStream(uri,new ByteArrayInputStream(converted));
            flow.run(()->v.export(id,0,uri));
            assertArrayEquals(converted,out.toByteArray());
            JSONObject saved=v.load(id);
            assertTrue(saved.getJSONArray("items").getJSONObject(0).getBoolean("exported"));
            WatchList.apply(saved,Set.of(Inspector.hex(Inspector.digest().digest(converted))));
            assertEquals(Inspector.BLOCK,saved.getJSONArray("items").getJSONObject(0).getString("state"));
            java.nio.file.Files.write(v.data(id).toPath(),zip("page.jpg",picture("jpg")));
            out.reset();assertThrows(ExecutionException.class,()->flow.run(()->v.export(id,0,uri)));assertEquals(0,out.size());
        }finally{flow.close();}
    }
}
