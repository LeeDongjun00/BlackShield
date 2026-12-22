package dev.dualos.aegis;

import android.content.*;
import android.net.Uri;
import android.os.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.*;
import org.robolectric.shadow.api.Shadow;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class) @Config(sdk=35)
public class VaultFlowTest {
    @Test public void summaryIndexMigratesPagesAndRefreshes()throws Exception{
        String id="";
        for(int i=0;i<65;i++){
            id=java.util.UUID.randomUUID().toString();
            vault.save(new JSONObject().put("id",id).put("name","Book"+i).put("bytes",100-i).put("time",i));
        }
        assertEquals(65,vault.count());
        var page=vault.index.page("book","전체",false,0);
        assertEquals(65,page.total());assertEquals(30,page.rows().size());
        assertEquals("Book64",page.rows().get(0).name());
        assertEquals(5,vault.index.page("","미완료",false,60).rows().size());
        assertEquals("Book0",vault.index.page("","전체",true,0).rows().get(0).name());
        vault.save(new JSONObject().put("id",id).put("name","수정됨"));
        assertEquals(1,vault.index.page("수정","전체",false,0).total());
        vault.remove(id);assertEquals(64,vault.count());
        assertEquals(0,vault.index.page("수정","전체",false,0).total());
        assertEquals(64,new VaultIndex(vault).page("","전체",false,0).total());
    }
    Vault vault;
    ExecutorService worker;
    @Before public void setup(){
        android.app.Application app=RuntimeEnvironment.getApplication();
        vault=Vault.get(app);worker=Executors.newSingleThreadExecutor();
        ShadowApplication shadow=Shadow.extract(app);
        ScanService service=Robolectric.buildService(ScanService.class).create().get();
        shadow.setComponentNameAndServiceForBindService(new ComponentName(app,ScanService.class),service.onBind(null));
    }
    static class Album extends ContentProvider {
        final java.util.Map<Long,ContentValues> values=new java.util.HashMap<>();
        long next;
        boolean corrupt;
        public boolean onCreate(){return true;}
        public String getType(Uri uri){return "image/png";}
        File file(long id){return new File(getContext().getCacheDir(),"album"+id);}
        public Uri insert(Uri uri,ContentValues v){
            assertEquals(1,v.getAsInteger("is_pending").intValue());
            values.put(++next,new ContentValues(v));
            return ContentUris.withAppendedId(uri,next);
        }
        public int delete(Uri uri,String sel,String[] args){
            long id=ContentUris.parseId(uri);values.remove(id);file(id).delete();return 1;
        }
        public int update(Uri uri,ContentValues v,String sel,String[] args){
            values.get(ContentUris.parseId(uri)).putAll(v);return 1;
        }
        public android.database.Cursor query(Uri uri,String[] columns,String sel,String[] args,String sort){
            var c=new android.database.MatrixCursor(columns);
            values.forEach((k,v)->{
                if(args[0].equals(v.getAsString("relative_path"))&&v.getAsInteger("is_pending")==0)
                    c.addRow(new Object[]{k,v.getAsString("_display_name")});
            });
            return c;
        }
        public ParcelFileDescriptor openFile(Uri uri,String mode)throws FileNotFoundException{
            File file=file(ContentUris.parseId(uri));
            if(corrupt&&mode.equals("r"))throw new FileNotFoundException();
            return ParcelFileDescriptor.open(file,ParcelFileDescriptor.parseMode(mode));
        }
    }
    Album album(){
        Album provider=new Album();
        var info=new android.content.pm.ProviderInfo();info.authority="media";
        provider.attachInfo(vault.context,info);
        ShadowContentResolver.registerProviderInternal("media",provider);
        return provider;
    }
    @Test public void selectedPagesAreVerifiedAndReusedAcrossBatches()throws Exception{
        Album sink=album();
        byte[] jpeg=ComicTest.picture("jpg");
        byte[] data=ComicTest.zip("one.jpg",jpeg,"fake.jpg","MZunsafe".getBytes(),"two.jpg",jpeg,
            "inside.zip",ComicTest.zip("three.jpg",jpeg));
        run(()->vault.receive(new ByteArrayInputStream(data),"Test Album.zip","local",data.length));
        String id=vault.lastId;
        var pages=PngBatch.images(vault.load(id).getJSONArray("items"));
        assertEquals(3,pages.size());
        int last=pages.get(2).getInt("index");
        assertThrows(IOException.class,()->new PngBatch(vault,id).save(new int[]{1},(p,n,t)->true));
        assertEquals(8,run(()->new PngBatch(vault,id).preview(last)).getWidth());
        assertTrue(sink.values.isEmpty());
        String result=run(()->new PngBatch(vault,id).save(new int[]{last,0},(p,n,t)->true));
        assertTrue(result,result.contains("2장 저장"));
        assertEquals("001.png",sink.values.get(1L).getAsString("_display_name"));
        assertEquals("003.png",sink.values.get(2L).getAsString("_display_name"));
        assertEquals("Pictures/BlackShield/Test Album/",sink.values.get(1L).getAsString("relative_path"));
        assertEquals("png",ComicPage.signature(java.nio.file.Files.readAllBytes(sink.file(2).toPath())));
        assertEquals(0,sink.values.get(1L).getAsInteger("is_pending").intValue());
        result=run(()->new PngBatch(vault,id).save(new int[]{0,2,last},(p,n,t)->true));
        assertTrue(result,result.contains("1장 저장"));
        assertEquals(3,sink.values.size());
        assertEquals("002.png",sink.values.get(3L).getAsString("_display_name"));
        assertArrayEquals(data,java.nio.file.Files.readAllBytes(vault.data(id).toPath()));
    }
    @Test public void bookTransferContainsOnlyOrderedPngAndStableDigest()throws Exception{
        byte[] data=ComicTest.zip("one.jpg",ComicTest.picture("jpg"),"reject.jpg","MZbad".getBytes(),"two.png",ComicTest.picture("png"));
        run(()->vault.receive(new ByteArrayInputStream(data),"pages.zip","local",data.length));
        String id=vault.lastId;
        String first="";
        for(int attempt=0;attempt<2;attempt++){
            BookTransfer book=run(()->new PngBatch(vault,id).book((p,n,t)->true));
            assertEquals(2,book.count);assertEquals("pages",book.title);
            try(var input=new FileInputStream(book.file)){assertEquals(book.hash,Inspector.copy(input,null,Inspector.MAX_FILE));}
            try(var zip=new java.util.zip.ZipFile(book.file)){
                assertEquals(2,zip.size());
                for(String name:new String[]{"001.png","002.png"}){
                    try(var in=zip.getInputStream(zip.getEntry(name))){assertEquals("png",ComicPage.signature(in.readAllBytes()));}
                }
            }
            assertFalse(vault.load(id).has("exports"));
            var state=new Bundle();
            state.putString("bookName",book.file.getName());
            state.putInt("bookRequest",1001);
            var delivery=new BookDelivery();
            delivery.restore(state);
            Bundle saved=new Bundle();
            delivery.save(saved);
            var restored=new BookDelivery();
            restored.restore(saved);
            assertFalse(restored.result(vault,1002,-1));
            assertTrue(restored.result(vault,1001,attempt==0?0:-1));
            assertFalse(restored.result(vault,1001,-1));
            run(()->vault.worker.submit(()->true).get());
            assertEquals(attempt==1,vault.load(id).has("exports"));
            assertFalse(book.file.exists());
            assertFalse(BookDelivery.pending(vault,book.file.getName()).exists());
            if(attempt==0)first=book.hash;else assertEquals(first,book.hash);
        }
        assertArrayEquals(data,java.nio.file.Files.readAllBytes(vault.data(id).toPath()));
    }
    @Test public void receivedBookCanRetryAfterReceiptWriteFailure()throws Exception{
        byte[] data=ComicTest.zip("one.png",ComicTest.picture("png"));
        run(()->vault.receive(new ByteArrayInputStream(data),"retry.zip","local",data.length));
        String id=vault.lastId;
        BookTransfer book=run(()->new PngBatch(vault,id).book((p,n,t)->true));
        JSONObject original=vault.load(id);
        vault.save(new JSONObject().put("id",id).put("items",new JSONArray()));
        assertThrows(Exception.class,()->BookDelivery.finish(vault,book.file.getName(),true));
        assertFalse(vault.load(id).has("exports"));
        vault.save(original);
        BookDelivery.retry(vault);
        run(()->vault.worker.submit(()->true).get());
        assertTrue(vault.load(id).has("exports"));
    }
    @Test public void foregroundSaveRunsWithoutAnActivityAndCanRetry()throws Exception{
        Album sink=album();
        byte[] jpeg=ComicTest.picture("jpg");
        byte[] data=ComicTest.zip("one.jpg",jpeg,"two.jpg",jpeg);
        assertTrue(vault.start("테스트 수신",()->vault.receive(new ByteArrayInputStream(data),"pages.zip","local",data.length)));
        run(()->vault.worker.submit(()->true).get());
        assertEquals("",vault.phase);
        String id=vault.lastId;
        var intent=new Intent(vault.context,PngService.class).putExtra("record",id).putExtra("pages",new int[]{0,1});
        for(int attempt=0;attempt<2;attempt++){
            var service=Robolectric.buildService(PngService.class).create();
            service.get().onStartCommand(intent,0,1);
            long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(15);
            while(!vault.phase.isEmpty()&&System.nanoTime()<end){ShadowLooper.idleMainLooper();Thread.sleep(10);}
            assertEquals("",vault.phase);
            assertEquals(vault.message,2,sink.values.size());
            if(attempt==1)assertTrue(vault.message,vault.message.contains("이미 저장"));
            service.destroy();
        }
    }
    @Test public void failedPublishRemovesPendingImageAndKeepsOriginal()throws Exception{
        Album sink=album();sink.corrupt=true;
        byte[] png=ComicTest.picture("png");
        run(()->vault.receive(new ByteArrayInputStream(png),"sample.png","local",png.length));
        String id=vault.lastId;
        assertThrows(ExecutionException.class,()->run(()->new PngBatch(vault,id).save(new int[]{-1},(p,n,t)->true)));
        assertEquals(1,sink.next);assertTrue(sink.values.isEmpty());
        assertFalse(vault.load(id).has("exports"));
        assertArrayEquals(png,java.nio.file.Files.readAllBytes(vault.data(id).toPath()));
    }
    @After public void close(){worker.shutdownNow();vault.phase="";}
    <T>T run(Callable<T> job)throws Exception {
        Future<T> result=worker.submit(job);
        long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(16);
        while(!result.isDone()&&System.nanoTime()<end){ShadowLooper.idleMainLooper();Thread.sleep(5);}
        return result.get(1,TimeUnit.SECONDS);
    }
    @Test public void normalEntryInspectsMixedZipAndRejectsBlockedExport()throws Exception {
        byte[] mixed=Samples.archive();
        run(()->vault.receive(new ByteArrayInputStream(mixed),"shared.zip","example.test",mixed.length));
        JSONObject record=vault.load(vault.lastId);
        assertFalse(record.optString("error"),record.has("error"));
        assertEquals(4,record.getJSONArray("items").length());
        assertThrows(IOException.class,()->vault.export(vault.lastId,1,Uri.parse("content://dest/blocked")));
        Uri uri=Uri.parse("content://dest/verified.nes");ByteArrayOutputStream dest=new ByteArrayOutputStream();
        ShadowContentResolver resolver=Shadow.extract(vault.context.getContentResolver());
        resolver.registerOutputStream(uri,dest);resolver.registerInputStream(uri,new ByteArrayInputStream(Samples.rom()));
        run(()->vault.export(vault.lastId,0,uri));assertArrayEquals(Samples.rom(),dest.toByteArray());
        assertTrue(vault.load(vault.lastId).getJSONArray("items").getJSONObject(0).getBoolean("exported"));
    }
    @Test public void corruptDestinationCannotProduceSuccessReceipt()throws Exception {
        byte[] sample=Samples.rom();
        run(()->vault.receive(new ByteArrayInputStream(sample),"r.nes","local",sample.length));
        Uri uri=Uri.parse("content://dest/broken");ShadowContentResolver resolver=Shadow.extract(vault.context.getContentResolver());
        resolver.registerOutputStream(uri,new ByteArrayOutputStream());resolver.registerInputStream(uri,new ByteArrayInputStream(new byte[0]));
        assertThrows(ExecutionException.class,()->run(()->vault.export(vault.lastId,-1,uri)));
        assertTrue(vault.data(vault.lastId).exists());
        assertFalse(vault.load(vault.lastId).getJSONArray("items").getJSONObject(0).optBoolean("exported"));
    }
    static class Reply extends HttpURLConnection {
        final int status;
        final String type,location;
        final byte[] body;
        Reply(URL url,int status,String type,String location,byte[] body){
            super(url);this.status=status;this.type=type;this.location=location;this.body=body;
        }
        @Override public int getResponseCode(){return status;}
        @Override public String getContentType(){return type;}
        @Override public String getHeaderField(String name){return "Location".equalsIgnoreCase(name)?location:null;}
        @Override public long getContentLengthLong(){return body.length;}
        @Override public InputStream getInputStream(){return new ByteArrayInputStream(body);}
        @Override public void connect(){}
        @Override public void disconnect(){}
        @Override public boolean usingProxy(){return false;}
    }
    @Test public void browserRedirectReceivesAndScansWithoutForwardingPageCookie()throws Exception{
        String page="https://example.org/game?choice=1", next="https://cdn.example.org/game.zip";
        Reply first=new Reply(new URL(page),302,"text/html",next,new byte[0]);
        Reply last=new Reply(new URL(next),200,"application/zip",null,Samples.archive());
        android.webkit.CookieManager.getInstance().setCookie(page,"session=local");
        run(()->vault.download(page,page+"#section","TestBrowser",url->url.getHost().equals("example.org")?first:last,request->{
            assertEquals("cdn.example.org",request.host);assertEquals("game.zip",request.name);return true;
        }));
        assertEquals("session=local",first.getRequestProperty("Cookie"));
        assertNull(last.getRequestProperty("Cookie"));
        assertEquals(page,first.getRequestProperty("Referer"));
        assertEquals("https://example.org/",last.getRequestProperty("Referer"));
        assertEquals("TestBrowser",last.getRequestProperty("User-Agent"));
        var record=vault.load(vault.lastId);
        assertEquals("cdn.example.org",record.getString("source"));
        assertEquals(4,record.getJSONArray("items").length());
        assertEquals(Inspector.TEST,record.getJSONArray("items").getJSONObject(1).getString("state"));
    }
    @Test public void streamingHashCoversShortFinalBlock()throws Exception{
        byte[] payload=new byte[8*Inspector.MIB+37];
        new java.util.Random(81).nextBytes(payload);
        run(()->vault.download("https://example.org/book.bin",null,null,
            url->new Reply(url,200,"application/octet-stream",null,payload),r->true));
        var rec=vault.load(vault.lastId);
        assertEquals(Inspector.hex(Inspector.digest().digest(payload)),rec.getString("sha"));
        assertEquals(payload.length,rec.getLong("bytes"));
        assertFalse(rec.has("error"));
    }
    @Test public void htmlResponseDoesNotCreateDownloadRecord()throws Exception{
        String page="https://example.org/game";
        int before=vault.records().size();
        IOException failure=assertThrows(IOException.class,()->vault.download(page,page,null,
            url->new Reply(url,200,"text/html; charset=utf-8",null,new byte[]{1})));
        assertTrue(failure.getMessage().contains("웹페이지"));assertEquals(before,vault.records().size());
    }
    @Test public void resumeAfterTruncationValidatesRangeAndReassemblesOriginal()throws Exception{
        String url="https://example.org/rom.nes";byte[] rom=Samples.rom();
        byte[] prefix=java.util.Arrays.copyOf(rom,12);
        Reply cut=new Reply(new URL(url),200,"application/octet-stream",null,prefix){
            public long getContentLengthLong(){return rom.length;}
            public String getHeaderField(String name){return name.equals("ETag")?"\"sample-v1\"":null;}
        };
        assertThrows(IOException.class,()->vault.download(url,null,null,u->cut,req->true));
        assertEquals(1,vault.pendingTransfers().size());
        Reply tail=new Reply(new URL(url),206,"application/octet-stream",null,java.util.Arrays.copyOfRange(rom,12,rom.length)){
            public String getHeaderField(String name){return name.equals("ETag")?"\"sample-v1\"":name.equals("Content-Range")?
                "bytes 12-"+(rom.length-1)+"/"+rom.length:null;}
        };
        run(()->vault.download(url,null,null,u->tail,req->true));
        assertEquals("bytes=12-",tail.getRequestProperty("Range"));assertTrue(vault.pendingTransfers().isEmpty());
        assertArrayEquals(rom,java.nio.file.Files.readAllBytes(vault.data(vault.lastId).toPath()));
    }
    @Test public void changedRangeCannotAppendAndGameModeRejectsInstaller()throws Exception{
        String address="https://example.org/game";URL url=new URL(address);
        PartialDownload partial=new PartialDownload(vault.root,address);partial.begin(url,"rom.iso",10,"\"one\"",null,null,true);
        java.nio.file.Files.write(partial.data.toPath(),new byte[]{1,2});
        Reply changed=new Reply(url,206,"application/zip",null,new byte[8]);
        assertThrows(IOException.class,()->vault.download(address,null,null,u->changed,req->true));
        assertFalse(partial.data.exists());
        Reply apk=new Reply(url,200,"application/vnd.android.package-archive",null,new byte[]{1});
        assertThrows(IOException.class,()->vault.download(address,null,null,u->apk,req->{fail("unexpected approval");return true;},true,"game.iso"));
    }
    @Test public void rejectingChangedFinalFilePreventsReceipt()throws Exception{
        int before=vault.records().size();
        Reply response=new Reply(new URL("https://cdn.example.org/setup.apk"),200,"application/vnd.android.package-archive",null,Samples.rom());
        assertThrows(IOException.class,()->vault.download(response.getURL().toString(),null,null,url->response,request->{
            assertEquals("setup.apk",request.name);return false;
        }));
        assertEquals(before,vault.records().size());
    }
}
