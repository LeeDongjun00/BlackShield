package dev.dualos.aegis;

import android.app.*;
import android.view.*;
import android.widget.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.shadows.ShadowActivity;
import org.robolectric.shadows.ShadowWebView;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class) @Config(sdk=35)
public class InterfaceTest {
    @Test public void duplicateDownloadDoesNotStopRunningService()throws Exception{
        var service=Robolectric.buildService(TransferService.class).create().get();
        var running=TransferService.class.getDeclaredField("running");
        running.setAccessible(true);
        running.setBoolean(service,true);
        assertEquals(Service.START_NOT_STICKY,service.onStartCommand(new android.content.Intent(),0,2));
        assertTrue(running.getBoolean(service));
        org.robolectric.shadows.ShadowService shadow=Shadow.extract(service);
        assertFalse(shadow.isStoppedBySelf());
    }
    @Test public void privateDraftDoesNotCrossModes()throws Exception{
        var a=Robolectric.buildActivity(MainActivity.class).setup().get();
        var prefs=a.getSharedPreferences("browser",0);
        prefs.edit().putBoolean("private",true).apply();
        var composer=MainActivity.class.getDeclaredField("linkInput");
        composer.setAccessible(true);
        ((EditText)composer.get(a)).setText("https://secret.example/home");
        a.go("browser","");
        View root=a.getWindow().getDecorView();
        EditText input=(EditText)control(root,"브라우저 URL");
        input.setText("https://secret.example/private");
        assertFalse(input.isSaveEnabled());
        a.go("home","");
        prefs.edit().putBoolean("private",false).apply();
        assertEquals("",((EditText)composer.get(a)).getText().toString());
        a.go("browser","");
        assertEquals("",((EditText)control(root,"브라우저 URL")).getText().toString());
    }
    @Test public void videoCompatibilityIsPerHost(){
        var a=Robolectric.buildActivity(BrowserActivity.class,new android.content.Intent().putExtra("url","https://one.example/")).setup().get();
        var root=a.getWindow().getDecorView();
        control(root,"광고 차단 켜짐").performClick();
        var panel=org.robolectric.shadows.ShadowDialog.getLatestDialog();
        ((View)find(panel.getWindow().getDecorView(),"영상 호환 모드 켜기").getParent()).performClick();
        control(root,"광고 차단 켜짐").performClick();
        panel=org.robolectric.shadows.ShadowDialog.getLatestDialog();
        assertNotNull(find(panel.getWindow().getDecorView(),"영상 호환 모드 끄기"));
        panel.dismiss();
        a.openTab("https://two.example/",null);
        control(root,"광고 차단 켜짐").performClick();
        panel=org.robolectric.shadows.ShadowDialog.getLatestDialog();
        assertNotNull(find(panel.getWindow().getDecorView(),"영상 호환 모드 켜기"));
        panel.dismiss();
        a.closeAll();
    }
    @Test public void minimizedBrowserResumesAndPowerClosesAll(){
        var main=Robolectric.buildActivity(MainActivity.class).setup().get();
        var browser=Robolectric.buildActivity(BrowserActivity.class,new android.content.Intent().putExtra("url","https://one.example/")).setup().get();
        browser.openTab("https://two.example/",null);
        browser.onBackPressed();main.onResume();
        var root=main.getWindow().getDecorView();
        ShadowActivity shadow=Shadow.extract(main);
        assertEquals(MainActivity.class.getName(),shadow.getNextStartedActivity().getComponent().getClassName());
        ((View)find(root,"브라우저").getParent()).performClick();
        assertNull(shadow.getNextStartedActivity());
        ((View)find(root,"열린 탭 이어보기 · 2개").getParent()).performClick();
        var resume=shadow.getNextStartedActivity();
        assertNotNull(resume);assertNull(resume.getStringExtra("url"));
        control(root,"브라우저 전체 종료").performClick();
        assertTrue(browser.isFinishing());assertEquals(0,browser.tabCount());
        assertNull(BrowserActivity.active(main));
        assertTrue(BrowserPolicy.paths("/a/b/c").contains("/a/b/"));
        assertEquals(java.util.Set.of("/"),BrowserPolicy.paths("/bad;path"));
    }
    @Test public void updatesRejectIncompleteLists()throws Exception{
        assertThrows(java.io.IOException.class,()->AdUpdates.parse("127.0.0.1 invalid".getBytes()));
        var app=org.robolectric.RuntimeEnvironment.getApplication();
        try(var in=app.getAssets().open("adaway.txt")){
            assertTrue(AdUpdates.parse(in.readAllBytes()).contains("doubleclick.net"));
        }
    }
    @Test public void meterLimitsUpdatesAndKeepsHomeViews(){
        var meter=new TransferMeter(0,1024,5120);
        int count=0;
        for(int ms=1;ms<=1000;ms++)if(meter.sample(ms,1024+ms)!=null)count++;
        assertEquals(3,count);
        assertTrue(meter.sample(2000,3072).contains("60% · 약 2초"));
        assertFalse(new TransferMeter(0,0,-1).sample(500,120).contains("남음"));
        var a=Robolectric.buildActivity(MainActivity.class).setup().get();
        var vault=Vault.get(a);
        vault.phase="격리 다운로드 중";a.changed();
        View root=a.getWindow().getDecorView(),card=find(root,"격리함");
        vault.transfer("속도 표시");org.robolectric.shadows.ShadowLooper.idleMainLooper();
        assertSame(card,find(root,"격리함"));assertNotNull(find(root,"속도 표시"));
        vault.phase="";vault.transferText="";
    }
    @Test public void resultButtonCopiesMemberAndContainerEvidenceOnly()throws Exception{
        MainActivity activity=Robolectric.buildActivity(MainActivity.class).setup().get();
        var row=new org.json.JSONObject().put("index",0).put("name","game.iso").put("sha","b".repeat(64))
            .put("sha1","c".repeat(40)).put("size",855638016)
            .put("state",Inspector.HOLD).put("reason","원본 대조 필요");
        var rec=new org.json.JSONObject().put("name","game.zip").put("sha","a".repeat(64))
            .put("source","private.example").put("items",new org.json.JSONArray().put(row));
        activity.detail(rec);
        View button=find(activity.getWindow().getDecorView(),"AI에 물어볼 내용 복사");
        assertNotNull(button);
        ((View)button.getParent()).performClick();
        var clip=activity.getSystemService(android.content.ClipboardManager.class).getPrimaryClip();
        String report=clip.getItemAt(0).getText().toString();
        assertTrue(report.contains("격리 파일 전체 SHA-256: "+"a".repeat(64)));
        assertTrue(report.contains("이 항목의 SHA-256: "+"b".repeat(64)));
        assertTrue(report.contains("이 항목의 크기(바이트): 855638016"));
        assertTrue(report.contains("이 항목의 SHA-1: "+"c".repeat(40)));
        assertTrue(report.contains("https://www.virustotal.com/gui/search/"+"c".repeat(40)));
        assertTrue(report.contains("압축 내부 항목")&&report.contains("보류")&&report.contains("원본 대조 필요"));
        assertFalse(report.contains("private.example"));
    }
    @Test public void finalResponsePromptRecordsUserDecision(){
        MainActivity activity=Robolectric.buildActivity(MainActivity.class).setup().get();
        Vault vault=Vault.get(activity);
        Vault.DownloadApproval request=new Vault.DownloadApproval("setup.apk","cdn.example.org","application/octet-stream",128);
        vault.pendingDownload=request;activity.changed();
        Dialog dialog=org.robolectric.shadows.ShadowDialog.getLatestDialog();
        assertNotNull(find(dialog.getWindow().getDecorView(),"최종 수신 파일 확인"));
        dialog.dismiss();org.robolectric.shadows.ShadowLooper.idleMainLooper();
        assertFalse(request.accepted);assertEquals(0,request.answer.getCount());
        vault.pendingDownload=null;activity.changed();
    }
    @Test public void imagePickerKeepsChoicesAcrossPages()throws Exception{
        var a=Robolectric.buildActivity(MainActivity.class).setup().get();
        String id=java.util.UUID.randomUUID().toString();
        var rows=new org.json.JSONArray();
        for(int i=0;i<32;i++)rows.put(new org.json.JSONObject().put("index",i).put("state","image").put("name","p"+i+".jpg"));
        Vault.get(a).save(new org.json.JSONObject().put("id",id).put("name","pictures.zip").put("items",rows));
        a.go("vault",id);
        View root=a.getWindow().getDecorView();
        assertNotNull(find(root,"전체 32장 PNG 저장"));
        assertNotNull(find(root,"이 이미지 1장 저장"));
        ((View)find(root,"직접 선택해서 저장").getParent()).performClick();
        find(root,"1번 이미지 선택").performClick();
        ((View)find(root,"다음").getParent()).performClick();
        find(root,"31번 이미지 선택").performClick();
        assertNotNull(find(root,"선택한 2장 PNG 저장"));
        ((View)find(root,"이전").getParent()).performClick();
        assertTrue(((android.widget.CheckBox)find(root,"1번 이미지 선택")).isChecked());
        find(root,"선택한 2장 PNG 저장").performClick();
        org.robolectric.shadows.ShadowApplication app=Shadow.extract(a.getApplication());
        var intent=app.getNextStartedService();
        assertArrayEquals(new int[]{0,30},intent.getIntArrayExtra("pages"));
    }
    View find(View v,String text){
        if(v instanceof TextView && text.contentEquals(((TextView)v).getText()))return v;
        if(v instanceof ViewGroup g)for(int i=0;i<g.getChildCount();i++){View r=find(g.getChildAt(i),text);if(r!=null)return r;}
        return null;
    }
    View control(View root,String description){
        var views=new java.util.ArrayList<View>();
        root.findViewsWithText(views,description,View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION);
        return views.get(0);
    }
    @Test public void userCanReachLabAndReturnToInbox(){
        MainActivity a=Robolectric.buildActivity(MainActivity.class).setup().get();
        View root=a.getWindow().getDecorView();
        assertNull(find(root,"검사 체험"));
        control(root,"설정").performClick();
        assertNotNull(find(root,"라이트 모드"));
        ((View)find(root,"검사 체험").getParent().getParent()).performClick();
        assertNotNull(find(root,"혼합 ZIP 검사"));assertNotNull(find(root,"키로거"));
        View scan=(View)find(root,"혼합 ZIP 검사").getParent();
        var ripple=(android.graphics.drawable.RippleDrawable)scan.getBackground();
        var colors=((android.graphics.drawable.GradientDrawable)ripple.getDrawable(0)).getColors();
        assertTrue(colors.length>=3);
        for(int color:colors)assertTrue(Math.abs(android.graphics.Color.red(color)-android.graphics.Color.blue(color))<=22);
        a.onBackPressed();assertNotNull(find(root,"라이트 모드"));
        a.onBackPressed();assertNotNull(control(root,"주소 보내기"));
    }
    @Test public void lightModePersistsAndKeepsSettingsOpen(){
        var controller=Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity a=controller.get();
        a.go("settings","");
        View root=a.getWindow().getDecorView();
        assertFalse(a.light);
        find(root,"라이트 모드").performClick();
        assertTrue(a.getSharedPreferences("appearance",0).getBoolean("light",false));
        controller.recreate();
        a=controller.get();root=a.getWindow().getDecorView();
        assertTrue(a.light);assertTrue(((Switch)find(root,"라이트 모드")).isChecked());
        assertTrue(android.graphics.Color.luminance(a.BG)>0.8);
        assertTrue(android.graphics.Color.luminance(a.FG)<0.1);
        find(root,"라이트 모드").performClick();
        assertFalse(a.getSharedPreferences("appearance",0).getBoolean("light",true));
    }
    @Test public void savedSiteSurvivesRecreationAndOpensTheQuarantineBrowser()throws Exception{
        var controller=Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity activity=controller.get();
        var site=Vault.address("https://roms.example/games/psp");
        activity.getSharedPreferences("saved_sites",android.content.Context.MODE_PRIVATE).edit()
            .putString("addresses",new org.json.JSONArray().put(site.toString()).toString()).apply();
        SavedSites saved=new SavedSites(activity);
        assertEquals("roms.example",saved.list().get(0).title());
        assertFalse(saved.add(site,true));
        activity.render();
        ((View)find(activity.getWindow().getDecorView(),"저장한 사이트").getParent()).performClick();
        control(activity.getWindow().getDecorView(),"roms.example 별칭 편집").performClick();
        var edit=org.robolectric.shadows.ShadowDialog.getLatestDialog().getWindow().getDecorView();
        ((EditText)find(edit,"")).setText("PSP 롬");
        ((View)find(edit,"저장").getParent()).performClick();
        controller.recreate();
        activity=controller.get();
        View root=activity.getWindow().getDecorView();
        assertNotNull(find(root,"저장한 사이트"));
        assertNull(find(root,"다운로드 링크"));
        assertNotNull(find(root,"PSP 롬"));
        View address=find(root,site.toString());
        assertNotNull(address);
        ((View)address.getParent()).performClick();
        ShadowActivity shadow=Shadow.extract(activity);
        var browser=shadow.getNextStartedActivityForResult();
        assertEquals(BrowserActivity.class.getName(),browser.intent.getComponent().getClassName());
        assertEquals(site.toString(),browser.intent.getStringExtra("url"));
        assertTrue((browser.intent.getFlags()&android.content.Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)!=0);
        saved.rename(site," ");
        assertEquals("roms.example",saved.list().get(0).title());
        saved.remove(site);
        assertTrue(new SavedSites(activity).list().isEmpty());
    }
    @Test public void browserStartKeepsPinnedSitesSeparateFromDownloadsAndHistory()throws Exception{
        MainActivity a=Robolectric.buildActivity(MainActivity.class).setup().get();
        var saved=new SavedSites(a);
        var site=Vault.address("https://site.example/path");
        saved.add(site);saved.rename(site,"도서관");saved.add(Vault.address("https://download.example/a.zip"),true);
        BrowserShortcuts sites=new BrowserShortcuts(a);
        sites.visit("https://site.example/path");sites.visit("https://site.example/other");
        sites.visit("https://reader.example/book?secret=123");
        assertTrue(sites.frequent(saved.list()).isEmpty());
        sites.visit("https://reader.example/different");
        assertEquals("https://reader.example/",sites.frequent(saved.list()).get(0).address().toString());
        assertEquals(1,sites.frequent(saved.list()).size());
        a.go("browser","");
        View root=a.getWindow().getDecorView();
        assertNull(find(root,"download.example"));
        assertNotNull(find(root,"reader.example"));
        control(root,"도서관 열기").performLongClick();
        Dialog edit=org.robolectric.shadows.ShadowDialog.getLatestDialog();
        assertNotNull(find(edit.getWindow().getDecorView(),"아이콘 이미지 선택"));edit.dismiss();
        control(root,"도서관 열기").performClick();
        ShadowActivity shadow=Shadow.extract(a);
        assertEquals(site.toString(),shadow.getNextStartedActivity().getStringExtra("url"));
        a.getSharedPreferences("browser",0).edit().putBoolean("private",true).apply();
        sites.visit("https://secret.example/");sites.visit("https://secret.example/");
        assertTrue(sites.frequent(saved.list()).isEmpty());
        a.getSharedPreferences("browser",0).edit().putBoolean("private",false).apply();
        assertEquals(1,sites.frequent(saved.list()).size());
        sites.enabled(false);sites.enabled(true);
        assertTrue(sites.frequent(saved.list()).isEmpty());
        a.onBackPressed();assertNotNull(find(root,"브라우저"));
    }
    @Test public void iconIsCroppedStoredAndRemovedWithShortcut()throws Exception{
        var app=org.robolectric.RuntimeEnvironment.getApplication();
        var input=android.graphics.ImageDecoder.createSource(java.nio.ByteBuffer.wrap(ComicTest.picture("png")));
        var site=Vault.address("https://sample.example/");
        var saved=new SavedSites(app);saved.add(site);
        var icons=new BrowserShortcuts(app);
        assertThrows(java.io.IOException.class,()->icons.setIcon(site.toString(),android.net.Uri.parse("file:///untrusted")));
        icons.setIcon(site.toString(),input);
        assertEquals(160,icons.icon(site.toString()).getWidth());
        assertEquals(160,icons.icon(site.toString()).getHeight());
        var stale=new java.util.concurrent.atomic.AtomicBoolean();
        icons.loadIcon(site.toString(),bitmap->stale.set(true));
        saved.remove(site);
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        assertFalse(stale.get());
        assertNull(icons.icon(site.toString()));
    }
    @Test public void dashboardRoutesAndBrowserDoesNotSaveAddress(){
        MainActivity a=Robolectric.buildActivity(MainActivity.class).setup().get();
        View root=a.getWindow().getDecorView();
        assertEquals("블랙쉴드",a.getString(R.string.app_name));
        for(String title:new String[]{"격리함","저장한 사이트","다운로드 링크"}){
            ((View)find(root,title).getParent()).performClick();
            assertNotNull(find(root,title));
            assertNull(find(root,"브라우저"));
            a.onBackPressed();
            assertNotNull(find(root,"브라우저"));
        }
        ((View)find(root,"브라우저").getParent()).performClick();
        assertNotNull(find(root,"바로가기"));
        EditText field=(EditText)control(root,"브라우저 URL");
        View open=control(root,"사이트 열기");
        field.setText("http://example.org");open.performClick();
        assertNotNull(field.getError());
        field.setText("example.org/path");open.performClick();
        ShadowActivity shadow=Shadow.extract(a);
        var result=shadow.getNextStartedActivityForResult();
        assertEquals("https://example.org/path",result.intent.getStringExtra("url"));
        assertTrue(new SavedSites(a).list().isEmpty());
    }
    @Test public void sharedUrlIsCleanedAndSavedWithoutStartingADownload(){
        var intent=new android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain")
            .putExtra(android.content.Intent.EXTRA_TEXT,"게임 정보\n[다운로드](https://example.org/rom.nes)\nhttps://other.example/");
        MainActivity a=Robolectric.buildActivity(MainActivity.class,intent).setup().get();
        View root=a.getWindow().getDecorView();
        String url="https://example.org/rom.nes";
        assertNotNull(find(root,url));
        control(root,"주소 보내기").performClick();
        assertTrue(new SavedSites(a).list().get(0).download());
        assertTrue(Vault.get(a).phase.isEmpty());
        assertTrue(Vault.get(a).records().isEmpty());
        ((View)find(root,url).getParent()).performClick();
        Dialog dialog=org.robolectric.shadows.ShadowDialog.getLatestDialog();
        assertNotNull(find(dialog.getWindow().getDecorView(),"격리함에 받기"));
        assertTrue(Vault.get(a).phase.isEmpty());
    }
    @Test public void siteLinkIsSavedOnlyAfterConfirmation(){
        String url="https://example.org/catalog";
        var intent=new android.content.Intent(android.content.Intent.ACTION_SEND)
            .setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT,url);
        MainActivity a=Robolectric.buildActivity(MainActivity.class,intent).setup().get();
        View root=a.getWindow().getDecorView();
        SavedSites saved=new SavedSites(a);
        control(root,"주소 보내기").performClick();
        Dialog dialog=org.robolectric.shadows.ShadowDialog.getLatestDialog();
        View sheet=dialog.getWindow().getDecorView();
        assertNotNull(find(sheet,"사이트로 저장하시겠습니까?"));
        ((View)find(sheet,"아니오").getParent()).performClick();
        assertTrue(saved.list().isEmpty());
        assertNotNull(find(root,url));
        control(root,"주소 보내기").performClick();
        dialog=org.robolectric.shadows.ShadowDialog.getLatestDialog();
        ((View)find(dialog.getWindow().getDecorView(),"예").getParent()).performClick();
        assertEquals(url,saved.list().get(0).address().toString());
        assertFalse(saved.list().get(0).download());
        assertTrue(Vault.get(a).records().isEmpty());
    }
    @Test public void sharedLinkPreservesAddressAndSkipsUnsupportedOrInvalidCandidates()throws Exception{
        String url="https://example.org/game(v1)?ticket=a%2Fb&part=2#downloads";
        assertEquals(url,SharedLink.fromText(url).toString());
        assertEquals(url,SharedLink.fromText("게임 정보\u00a0<"+url+">\n추가 설명").toString());
        assertEquals(url,SharedLink.fromText("http://old.example https://user@bad.example ["+
            "게임]("+url+")").toString());
        assertThrows(java.io.IOException.class,()->SharedLink.fromText("설명만 있습니다"));
    }
    private android.webkit.WebResourceRequest request(String url,boolean main){
        return request(url,main,false);
    }
    private android.webkit.WebResourceRequest request(String url,boolean main,boolean gesture){
        return request(url,main,gesture,!gesture);
    }
    private android.webkit.WebResourceRequest request(String url,boolean main,boolean gesture,boolean redirect){
        return new android.webkit.WebResourceRequest(){
            public android.net.Uri getUrl(){return android.net.Uri.parse(url);}
            public boolean isForMainFrame(){return main;}
            public boolean isRedirect(){return redirect;}
            public boolean hasGesture(){return gesture;}
            public String getMethod(){return "GET";}
            public java.util.Map<String,String> getRequestHeaders(){return java.util.Collections.emptyMap();}
        };
    }
    @Test public void browserFiltersNetworksWithoutMatchingPathsOrSimilarDomains(){
        BrowserFilter filter=new BrowserFilter(org.robolectric.RuntimeEnvironment.getApplication().getAssets());
        filter.start("example.org");
        assertTrue(filter.blockRequest("analytics.163.com"));
        assertTrue(filter.blockRequest("new.DOUBLECLICK.net."));
        assertFalse(filter.blockNavigation("notdoubleclick.net"));
        assertFalse(filter.blockRequest("doubleclick.net.example.org"));
        assertFalse(filter.blockRequest("cdn.example.org"));
        assertFalse(filter.blockRequest(null));
    }
    @Test public void exceptionsApplyToSourceOnlyAndSurviveRecreation(){
        var assets=org.robolectric.RuntimeEnvironment.getApplication().getAssets();
        BrowserFilter filter=new BrowserFilter(assets);
        filter.start("popads.net");
        filter.toggle("POPADS.net.");
        assertFalse(filter.blockRequest("doubleclick.net"));
        filter.start("example.org");
        assertTrue(filter.blockNavigation("popads.net"));
        assertTrue(filter.blockRequest("popads.net"));
        assertTrue(filter.blockNavigation("analytics.163.com"));
        filter.blocked.set(3);
        var saved=new android.os.Bundle();
        filter.save(saved);
        var restored=new BrowserFilter(assets);
        assertTrue(restored.enabled("popads.net"));
        restored.restore(saved);
        assertEquals(3,restored.blocked.get());
        assertTrue(restored.blockNavigation("popads.net"));
        restored.start("popads.net");
        assertFalse(restored.enabled("popads.net"));
        assertFalse(restored.blockRequest("doubleclick.net"));
        restored.toggle("popads.net");
        assertTrue(restored.blockRequest("doubleclick.net"));
    }
    @Test public void browserAdExceptionsAreLocalAndKeepSchemeRestrictions(){
        var intent=new android.content.Intent().putExtra("url","https://example.org/game");
        BrowserActivity a=Robolectric.buildActivity(BrowserActivity.class,intent).setup().get();
        android.webkit.WebView web=a.findViewById(R.id.browser_view);
        var client=web.getWebViewClient();
        var ad=request("https://ad.doubleclick.net/ad.js",false);
        var jump=request("https://popads.net/offer",true);
        assertEquals(403,client.shouldInterceptRequest(web,ad).getStatusCode());
        assertTrue(client.shouldOverrideUrlLoading(web,jump));
        assertNull(client.shouldInterceptRequest(web,request("https://cdn.example.org/doubleclick.net/page.png",false)));
        assertFalse(client.shouldOverrideUrlLoading(web,request("https://cdn.example.org/file.zip",true,true)));
        client.onPageFinished(web,web.getUrl());
        ShadowWebView shadow=Shadow.extract(web);
        assertTrue(shadow.getLastEvaluatedJavascript().contains("adsbygoogle"));
        View root=a.getWindow().getDecorView();
        control(root,"광고 차단 켜짐").performClick();
        Dialog dialog=org.robolectric.shadows.ShadowDialog.getLatestDialog();
        ((View)find(dialog.getWindow().getDecorView(),"이 사이트에서 끄기").getParent()).performClick();
        assertNull(client.shouldInterceptRequest(web,ad));
        assertFalse(client.shouldOverrideUrlLoading(web,request("https://popads.net/offer",true,true)));
        assertTrue(client.shouldOverrideUrlLoading(web,request("intent://example.org",true)));
        assertTrue(client.shouldOverrideUrlLoading(web,request("http://example.org",true)));
        client.onPageStarted(web,"https://other.example.org",null);
        assertNotNull(client.shouldInterceptRequest(web,ad));
        client.onPageStarted(web,"https://example.org/game",null);
        assertNull(client.shouldInterceptRequest(web,ad));
        control(root,"광고 차단 꺼짐").performClick();
        dialog=org.robolectric.shadows.ShadowDialog.getLatestDialog();
        ((View)find(dialog.getWindow().getDecorView(),"이 사이트에서 켜기").getParent()).performClick();
        assertNotNull(client.shouldInterceptRequest(web,ad));
    }
    @Test public void cleanPreservesQueriesSignaturesAndFragments(){
        String address="https://news.example/a?x=1%2B2&x=3#utm_campaign=q";
        assertEquals(address,BrowserPolicy.clean("https://news.example/a?utm_source=z&x=1%2B2&x=3&FbCLid=9#utm_campaign=q"));
        String signed=address.replace("#","&X-Amz-Signature=123&utm_source=hi#");
        assertEquals(signed,BrowserPolicy.clean(signed));
        assertEquals("https://example.org/#top",BrowserPolicy.clean("https://example.org/?%75tm_id=1#top"));
        assertEquals(java.util.Set.of("id","s"),BrowserPolicy.cookieNames("id=secret; s=a=b; bad name=oops; id=2"));
        assertTrue(BrowserPolicy.cookieNames(null).isEmpty());
    }
    @Test public void siteCookiesRequireExplicitDeletionAndDoNotExposeValues(){
        String root="https://cookie.example.org/";
        var manager=android.webkit.CookieManager.getInstance();
        manager.setCookie(root,"session=privatevalue; Path=/; Secure");
        manager.setCookie("https://unrelated.example.net/","other=untouched; Path=/; Secure");
        var a=Robolectric.buildActivity(BrowserActivity.class,new android.content.Intent().putExtra("url",root+"page")).setup().get();
        control(a.getWindow().getDecorView(),"브라우저 도구").performClick();
        var menu=org.robolectric.shadows.ShadowDialog.getLatestDialog();
        ((View)find(menu.getWindow().getDecorView(),"쿠키 관리").getParent()).performClick();
        var dialog=org.robolectric.shadows.ShadowDialog.getLatestDialog();
        var rootView=dialog.getWindow().getDecorView();
        var matches=new java.util.ArrayList<View>();
        rootView.findViewsWithText(matches,"privatevalue",View.FIND_VIEWS_WITH_TEXT);
        assertTrue(matches.isEmpty());
        assertTrue(manager.getCookie(root).contains("privatevalue"));
        ((View)find(rootView,"이 호스트의 기본 쿠키 삭제").getParent()).performClick();
        assertTrue(manager.getCookie("https://unrelated.example.net/").contains("untouched"));
        assertFalse(String.valueOf(manager.getCookie(root)).contains("privatevalue"));
    }
    @Test public void webPermissionsAreDenied(){
        String url="https://example.org/";
        var a=Robolectric.buildActivity(BrowserActivity.class,new android.content.Intent().putExtra("url",url)).setup().get();
        android.webkit.WebView web=a.findViewById(R.id.browser_view);
        boolean[] denied={false};
        web.getWebChromeClient().onPermissionRequest(new android.webkit.PermissionRequest(){
            public android.net.Uri getOrigin(){return android.net.Uri.parse(url);}
            public String[] getResources(){return new String[]{"notifications"};}
            public void grant(String[] permissions){fail("web request granted");}
            public void deny(){denied[0]=true;}
        });
        assertTrue(denied[0]);
    }
    @Test public void clicksAreBoundToOneAddressAndExpire(){
        var p=new BrowserPolicy();
        p.clicked("a",0);
        assertFalse(p.consume("b",1));
        assertFalse(p.consume("a",2));
        p.clicked("a",3);
        assertFalse(p.consume("a",10004));
        assertTrue(BrowserPolicy.ask("x","y",false,false));
        assertTrue(BrowserPolicy.ask("x","y",true,true));
        assertFalse(BrowserPolicy.ask("x","X.",false,true));
    }
    @Test public void translationChoicesSurviveBrowserToolChanges(){
        var intent=new android.content.Intent().putExtra("url","https://example.org/book");
        var a=Robolectric.buildActivity(BrowserActivity.class,intent).setup().get();
        for(String mode:new String[]{"페이지 번역","화면 글자 번역"}){
            control(a.getWindow().getDecorView(),"브라우저 도구").performClick();
            var tools=org.robolectric.shadows.ShadowDialog.getLatestDialog().getWindow().getDecorView();
            ((View)find(tools,mode).getParent()).performClick();
            Dialog panel=org.robolectric.shadows.ShadowDialog.getLatestDialog();
            var root=panel.getWindow().getDecorView();
            assertNotNull(find(root,"일본어 → 한국어"));
            assertNotNull(find(root,"영어 → 한국어"));
            assertEquals(mode.equals("페이지 번역"),find(root,"example.org 자동 번역 · 브라우저 종료까지")!=null);
            panel.dismiss();
        }
        a.closeAll();
    }
    @Test public void toolsLaunchGalleryAndHoldAutomaticDownload(){
        var intent=new android.content.Intent().putExtra("url","https://example.org/game");
        var a=Robolectric.buildActivity(BrowserActivity.class,intent).setup().get();
        android.webkit.WebView web=a.findViewById(R.id.browser_view);
        ShadowWebView browser=Shadow.extract(web);
        var tools=control(a.getWindow().getDecorView(),"브라우저 도구");
        tools.performClick();
        Dialog panel=org.robolectric.shadows.ShadowDialog.getLatestDialog();
        assertNotNull(find(panel.getWindow().getDecorView(),"쿠키 관리"));
        ((View)find(panel.getWindow().getDecorView(),"이미지 모아보기").getParent()).performClick();
        assertTrue(browser.getLastEvaluatedJavascript().contains("document.images"));
        browser.getDownloadListener().onDownloadStart("https://cdn.example.org/book.zip","agent","","application/zip",100);
        assertFalse(org.robolectric.shadows.ShadowDialog.getLatestDialog().isShowing());
        tools.performClick();
        panel=org.robolectric.shadows.ShadowDialog.getLatestDialog();
        ((View)find(panel.getWindow().getDecorView(),"보류 파일 확인").getParent()).performClick();
        panel=org.robolectric.shadows.ShadowDialog.getLatestDialog();
        find(panel.getWindow().getDecorView(),"book.zip\ncdn.example.org").performClick();
        assertNotNull(find(org.robolectric.shadows.ShadowDialog.getLatestDialog().getWindow().getDecorView(),"격리함에 받기"));
        assertFalse(a.isFinishing());
    }
    @Test public void toolsStayAvailableOnBlankPage(){
        var a=Robolectric.buildActivity(BrowserActivity.class,new android.content.Intent().putExtra("url","https://one.example/")).setup().get();
        android.webkit.WebView web=a.findViewById(R.id.browser_view);
        web.loadUrl("about:blank");
        for(int i=0;i<3;i++){
            control(a.getWindow().getDecorView(),"브라우저 도구").performClick();
            Dialog menu=org.robolectric.shadows.ShadowDialog.getLatestDialog();
            var root=menu.getWindow().getDecorView();
            assertNotNull(find(root,"이미지 모아보기"));
            assertNotNull(find(root,"다운로드 보호"));
            ((View)find(root,"HTTPS 연결 보호 · 꺼짐").getParent()).performClick();
            var network=org.robolectric.shadows.ShadowDialog.getLatestDialog();
            assertNotNull(find(network.getWindow().getDecorView(),"HTTPS 연결 보호"));
            network.dismiss();
        }
        a.closeAll();
    }
    @Test public void addressRedirectIsScopedAndExpires(){
        var policy=new BrowserPolicy();
        String entered="https://example.org/";
        policy.entered(entered,50);
        assertTrue(policy.fromAddress(entered,false,51));
        assertTrue(policy.fromAddress("https://www.example.org/welcome",true,53));
        assertFalse(policy.fromAddress("https://example.org.evil.example/",true,55));
        assertFalse(policy.fromAddress(entered,true,56));
        policy.entered(entered,100);
        assertFalse(policy.fromAddress("https://www.example.org/",true,12500));
        policy.entered(entered,100);
        assertFalse(policy.fromAddress("https://www.example.org:8443/",true,110));
    }
    @Test public void failedGetCanRetryFromErrorDocument(){
        String url="https://one.example/file";
        var a=Robolectric.buildActivity(BrowserActivity.class,new android.content.Intent().putExtra("url",url)).setup().get();
        android.webkit.WebView web=a.findViewById(R.id.browser_view);
        var error=new android.webkit.TestPageError();
        web.getWebViewClient().onReceivedError(web,request(url,true),error);
        web.loadUrl("about:blank");
        find(a.getWindow().getDecorView(),"다시 시도").performClick();
        assertEquals(url,web.getUrl());
        assertFalse(web.getWebViewClient().shouldOverrideUrlLoading(web,request("https://www.one.example/",true)));
        a.closeAll();
    }
    @Test public void externalRedirectNeedsConfirmationAndStrongModeChecksClicks(){
        var intent=new android.content.Intent().putExtra("url","https://example.org/game");
        var a=Robolectric.buildActivity(BrowserActivity.class,intent).setup().get();
        android.webkit.WebView web=a.findViewById(R.id.browser_view);
        var client=web.getWebViewClient();
        String target="https://other.example.net/file";
        assertTrue(client.shouldOverrideUrlLoading(web,request(target,true)));
        View root=a.getWindow().getDecorView();
        assertNotNull(find(root,"이번만 이동"));
        control(root,"안내 닫기").performClick();
        assertEquals("https://example.org/game",web.getUrl());
        control(a.getWindow().getDecorView(),"광고 차단 켜짐").performClick();
        Dialog dialog=org.robolectric.shadows.ShadowDialog.getLatestDialog();
        ((View)find(dialog.getWindow().getDecorView(),"강력 모드 적용").getParent()).performClick();
        assertTrue(client.shouldOverrideUrlLoading(web,request(target,true,true)));
        find(root,"이번만 이동").performClick();
        assertEquals(target,web.getUrl());
    }
    @Test public void clickedDownloadFollowsHttpsRedirectsUntilConfirmed(){
        var intent=new android.content.Intent().putExtra("url","https://example.org/game");
        var a=Robolectric.buildActivity(BrowserActivity.class,intent).setup().get();
        android.webkit.WebView web=a.findViewById(R.id.browser_view);
        var client=web.getWebViewClient();
        String target="https://cdn.example.net/export.php?token=abc";
        assertFalse(client.shouldOverrideUrlLoading(web,request("https://example.org/download",true,true)));
        assertFalse(client.shouldOverrideUrlLoading(web,request("https://example.org/prepare",true)));
        assertFalse(client.shouldOverrideUrlLoading(web,request(target,true)));
        ShadowWebView browser=Shadow.extract(web);
        browser.getDownloadListener().onDownloadStart(target,"Agent","attachment; filename=book.zip","application/zip",128);
        assertNull(a.takeDownload());
        var dialog=org.robolectric.shadows.ShadowDialog.getLatestDialog();
        assertTrue(dialog.isShowing());
        ((View)find(dialog.getWindow().getDecorView(),"격리함에 받기").getParent()).performClick();
        assertEquals(target,a.takeDownload().getStringExtra("url"));
        a.closeAll();
    }
    @Test public void redirectsCannotRenewOrReuseDownloadClick(){
        var p=new BrowserPolicy();
        assertFalse(p.followRedirect("b",0));
        p.clicked("a",0);
        assertFalse(p.followRedirect("b",3001));
        p.clicked("a",0);
        assertTrue(p.followRedirect("b",2900));
        assertTrue(p.followRedirect("b",9000));
        assertFalse(p.followRedirect("c",10001));
        assertFalse(p.consume("c",10002));
        p.clicked("a",0);
        for(int i=1;i<=6;i++)assertTrue(p.followRedirect("b",i));
        assertFalse(p.followRedirect("b",7));
        assertFalse(p.consume("b",8));
        p.clicked("a",0);
        assertTrue(p.followRedirect("b",1));
        assertTrue(p.consume("b",9999));
        assertFalse(p.consume("b",10000));
    }
    @Test public void scriptOrCommittedDocumentCannotInheritClick(){
        var intent=new android.content.Intent().putExtra("url","https://example.org/game");
        var a=Robolectric.buildActivity(BrowserActivity.class,intent).setup().get();
        android.webkit.WebView web=a.findViewById(R.id.browser_view);
        var client=web.getWebViewClient();
        String start="https://example.org/download",target="https://cdn.example.net/file";
        assertFalse(client.shouldOverrideUrlLoading(web,request(start,true,true)));
        assertFalse(client.shouldOverrideUrlLoading(web,request(start,true,false,false)));
        assertTrue(client.shouldOverrideUrlLoading(web,request(target,true)));
        assertFalse(client.shouldOverrideUrlLoading(web,request(start,true,true)));
        client.onPageCommitVisible(web,start);
        assertTrue(client.shouldOverrideUrlLoading(web,request(target,true)));
        a.closeAll();
    }
    @Test public void browserConfirmsHttpsAttachmentBeforeReturningIt(){
        var intent=new android.content.Intent().putExtra("url","https://example.org/game");
        BrowserActivity a=Robolectric.buildActivity(BrowserActivity.class,intent).setup().get();
        android.webkit.WebView web=a.findViewById(R.id.browser_view);
        assertFalse(web.getSettings().getAllowContentAccess());
        assertFalse(web.getSettings().getAllowFileAccess());
        ShadowWebView browser=Shadow.extract(web);
        var listener=browser.getDownloadListener();
        String url="https://cdn.example.org/file";
        assertFalse(web.getWebViewClient().shouldOverrideUrlLoading(web,request(url,true,true)));
        listener.onDownloadStart(url,"BrowserAgent","attachment; filename=sample.zip","application/zip",128);
        Dialog dialog=org.robolectric.shadows.ShadowDialog.getLatestDialog();
        assertTrue(dialog.isShowing());assertFalse(a.isFinishing());
        ((View)find(dialog.getWindow().getDecorView(),"격리함에 받기").getParent()).performClick();
        assertFalse(a.isFinishing());assertTrue(a.returning());
        var result=a.takeDownload();
        assertEquals(url,result.getStringExtra("url"));
        assertEquals("BrowserAgent",result.getStringExtra("agent"));
        assertNull(a.takeDownload());
    }
    @Test public void videoDownloadStaysPendingEvenAfterGesture(){
        var intent=new android.content.Intent().putExtra("url","https://example.org/game");
        var a=Robolectric.buildActivity(BrowserActivity.class,intent).setup().get();
        android.webkit.WebView web=a.findViewById(R.id.browser_view);
        ShadowWebView shadow=Shadow.extract(web);
        String url="https://example.org/file";
        assertFalse(web.getWebViewClient().shouldOverrideUrlLoading(web,request(url,true,true)));
        web.getWebChromeClient().onShowCustomView(new View(a),()->{});
        shadow.getDownloadListener().onDownloadStart(url,"agent","","application/zip",128);
        web.getWebChromeClient().onHideCustomView();
        shadow.getDownloadListener().onDownloadStart(url,"agent","","application/zip",128);
        var dialog=org.robolectric.shadows.ShadowDialog.getLatestDialog();
        assertTrue(dialog==null||!dialog.isShowing());
        assertNull(a.takeDownload());
        a.closeAll();
    }
    @Test public void brandAndTabsRestoreAndMinimize(){
        var intent=new android.content.Intent().putExtra("url","https://one.example/page");
        var controller=Robolectric.buildActivity(BrowserActivity.class,intent).setup();
        var a=controller.get();
        var root=a.getWindow().getDecorView();
        assertNotNull(find(root,"BlackShield"));
        var first=a.findViewById(R.id.browser_view);
        a.openTab("https://two.example/",null);
        assertEquals(2,a.tabCount());assertNotSame(first,a.findViewById(R.id.browser_view));
        control(root,"탭 목록").performClick();
        var panel=org.robolectric.shadows.ShadowDialog.getLatestDialog();
        find(panel.getWindow().getDecorView(),"one.example").performClick();
        assertSame(first,a.findViewById(R.id.browser_view));
        controller.recreate();a=controller.get();root=a.getWindow().getDecorView();
        assertEquals(2,a.tabCount());assertNotNull(find(root,"one.example"));
        control(root,"현재 탭 닫기").performClick();
        assertEquals(1,a.tabCount());assertNotNull(find(root,"two.example"));
        a.onBackPressed();assertFalse(a.isFinishing());assertTrue(a.returning());
        a.closeAll();assertTrue(a.isFinishing());assertEquals(0,a.tabCount());
    }
    @Test public void browserRejectsExternalSchemesAndLimitsSessionScope()throws Exception{
        assertFalse(BrowserActivity.allowed("intent://other"));
        assertFalse(BrowserActivity.allowed("blob:https://example.org/file"));
        assertFalse(BrowserActivity.allowed("content://com.example/file"));
        var page=Vault.address("https://example.org/game");
        assertTrue(Vault.sameOrigin(page,Vault.address("https://EXAMPLE.org:443/file")));
        assertFalse(Vault.sameOrigin(page,Vault.address("https://cdn.example.org/file")));
        assertFalse(Vault.sameOrigin(page,Vault.address("https://example.org:8443/file")));
    }
}
