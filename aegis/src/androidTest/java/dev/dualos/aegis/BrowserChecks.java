package dev.dualos.aegis;

import android.app.*;
import android.content.*;
import android.os.*;
import android.view.*;
import android.view.inspector.WindowInspector;
import android.webkit.*;
import android.widget.*;
import java.io.*;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;

final class BrowserChecks {
    private final Instrumentation runner;
    private final Bundle report;
    private volatile MainActivity home;
    private BrowserActivity browser;
    private static final String ORIGIN="https://127.0.0.1:0/";
    BrowserChecks(Instrumentation runner,Bundle report){this.runner=runner;this.report=report;}
    private void ui(Runnable task)throws Exception{
        FutureTask<Void> call=new FutureTask<>(task,null);
        runner.runOnMainSync(call);call.get();
    }
    private void waitFor(String stage,BooleanSupplier done)throws Exception{
        report.putString("stage",stage);
        for(int i=0;i<("tls".equals(stage)?240:80);i++){
            boolean[] ok={false};
            ui(()->ok[0]=done.getAsBoolean());
            if(ok[0])return;
            SystemClock.sleep(100);
        }
        throw new IOException("timeout "+stage);
    }
    private View find(View root,String label){
        if(label.equals(root.getContentDescription())||root instanceof TextView t&&label.contentEquals(t.getText()))return root;
        if(root instanceof ViewGroup g)for(int i=0;i<g.getChildCount();i++){
            View view=find(g.getChildAt(i),label);if(view!=null)return view;
        }
        return null;
    }
    private View lookup(String label){
        for(View root:WindowInspector.getGlobalWindowViews()){
            View found=find(root,label);if(found!=null&&found.isShown())return found;
        }
        return null;
    }
    private void press(String label)throws Exception{
        waitFor(label,()->lookup(label)!=null);
        ui(()->{
            View view=lookup(label);
            while(!view.isClickable())view=(View)view.getParent();
            if(!view.performClick()&&!(view instanceof CompoundButton))throw new IllegalStateException(label);
        });
    }
    private void image()throws Exception{
        CountDownLatch page=new CountDownLatch(1);
        WebView web=browser.findViewById(R.id.browser_view);
        ui(()->{
            web.stopLoading();
            web.setWebViewClient(new WebViewClient(){
                @Override public WebResourceResponse shouldInterceptRequest(WebView v,WebResourceRequest request){
                    String svg="<svg xmlns='http://www.w3.org/2000/svg' width='800' height='800'><rect width='800' height='800' fill='teal'/></svg>";
                    return new WebResourceResponse("image/svg+xml","utf-8",new ByteArrayInputStream(svg.getBytes()));
                }
                @Override public void onPageFinished(WebView v,String url){if(url.equals(ORIGIN+"sample"))page.countDown();}
            });
            web.loadDataWithBaseURL(ORIGIN+"sample","<body style='margin:0'><img style='width:100vw;height:100vh' src='/test.png'></body>","text/html","utf-8",null);
        });
        if(!page.await(6,TimeUnit.SECONDS))throw new IOException("test page not loaded");
        SystemClock.sleep(500);
        long down=SystemClock.uptimeMillis();
        for(int action:new int[]{MotionEvent.ACTION_DOWN,MotionEvent.ACTION_UP}){
            ui(()->{
                MotionEvent event=MotionEvent.obtain(down,SystemClock.uptimeMillis(),action,web.getWidth()/2f,web.getHeight()/2f,0);
                web.dispatchTouchEvent(event);event.recycle();
            });
            if(action==0)SystemClock.sleep(ViewConfiguration.getLongPressTimeout()+450);
        }
        waitFor("image-confirm",()->lookup("격리함에 받기")!=null);
        report.putBoolean("imagePrompt",true);
        press("닫기");
    }
    private void themes()throws Exception{
        for(int i=0;i<2;i++){
            MainActivity before=home;
            ui(()->{
                View button=lookup("주소 보내기");
                android.graphics.Rect bounds=new android.graphics.Rect();
                if(!button.getGlobalVisibleRect(bounds)||bounds.width()<home.d(47))throw new IllegalStateException("send size");
                android.graphics.Bitmap bitmap=android.graphics.Bitmap.createBitmap(button.getWidth(),button.getHeight(),android.graphics.Bitmap.Config.ARGB_8888);
                button.draw(new android.graphics.Canvas(bitmap));
                double lo=1,hi=0;
                for(int x=bitmap.getWidth()/4;x<bitmap.getWidth()*3/4;x++)for(int y=bitmap.getHeight()/4;y<bitmap.getHeight()*3/4;y++){
                    double value=android.graphics.Color.luminance(bitmap.getPixel(x,y));
                    lo=Math.min(lo,value);hi=Math.max(hi,value);
                }
                bitmap.recycle();
                double contrast=(hi+.05)/(lo+.05);
                report.putDouble(home.light?"light":"dark",contrast);
                if(contrast<3)throw new IllegalStateException("send contrast");
            });
            press("설정");
            press("라이트 모드");
            waitFor("appearance",()->home!=before&&home.hasWindowFocus()&&home.light!=before.light);
            ui(()->home.go("home",""));
            runner.waitForIdleSync();
        }
    }
    private void receipt()throws Exception{
        Vault vault=Vault.get(home);
        byte[] payload=Samples.rom();
        String name="offline-"+SystemClock.elapsedRealtime()+".nes";
        ui(()->home.task("검증 파일 수신",true,()->vault.download(ORIGIN+name,null,null,url->new java.net.HttpURLConnection(url){
            public void connect(){}
            public void disconnect(){}
            public boolean usingProxy(){return false;}
            public int getResponseCode(){return 200;}
            public long getContentLengthLong(){return payload.length;}
            public String getContentType(){return "application/octet-stream";}
            public InputStream getInputStream(){return new ByteArrayInputStream(payload);}
        })));
        press("격리함에 받기");
        waitFor("file-detail",()->lookup("검사 결과  1")!=null&&lookup(name)!=null);
        String id=vault.lastId;
        if(!Inspector.hex(Inspector.digest().digest(payload)).equals(vault.load(id).getString("sha")))throw new IOException("hash mismatch");
        press("격리함으로");
        waitFor("inbox",()->lookup(name)!=null);
        press("홈");
        vault.remove(id);
        report.putBoolean("receipt",true);
    }
    void privacy()throws Exception{
        var app=runner.getTargetContext();
        var prefs=app.getSharedPreferences("browser",0);
        String url="https://example.org/";
        var normal=CookieManager.getInstance();
        prefs.edit().putBoolean("private",true).apply();
        try{
            ui(()->normal.setCookie(url,"bsnormal=1; Secure"));
            waitFor("seed",()->String.valueOf(normal.getCookie(url)).contains("bsnormal=1"));
            Intent intent=new Intent(app,BrowserActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            BrowserPrivacy.put(intent,ORIGIN);
            browser=(BrowserActivity)runner.startActivitySync(intent);
            waitFor("private",()->browser.hasWindowFocus()&&browser.privacy!=null&&browser.privacy.hidden());
            CookieManager[] session={null};
            ui(()->{
                if((browser.getWindow().getAttributes().flags&WindowManager.LayoutParams.FLAG_SECURE)==0)throw new AssertionError("insecure");
                session[0]=browser.privacy.cookies();
                if(session[0].getCookie(url)!=null)throw new AssertionError("cookie leak");
                session[0].setCookie(url,"bssecret=1; Secure");
            });
            waitFor("secret",()->String.valueOf(session[0].getCookie(url)).contains("bssecret=1"));
            ui(()->{
                Bundle state=new Bundle();
                browser.onSaveInstanceState(state);
                if(state.containsKey("tabs")||state.containsKey("tab0"))throw new AssertionError("history");
                browser.closeAll();
            });
            waitFor("private-wipe",()->session[0].getCookie(url)==null);
            if(!String.valueOf(normal.getCookie(url)).contains("bsnormal=1")||
                 String.valueOf(normal.getCookie(url)).contains("bssecret"))throw new AssertionError("profile");
            report.putBoolean("isolation",true);
            prefs.edit().putBoolean("private",false).putBoolean("wipe",true).apply();
            browser=(BrowserActivity)runner.startActivitySync(new Intent(app,BrowserActivity.class)
                .putExtra("url",ORIGIN).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            waitFor("normal",browser::hasWindowFocus);
            ui(browser::closeAll);
            waitFor("normal-wipe",()->!BrowserPrivacy.clearing()&&normal.getCookie(url)==null);
            prefs.edit().putBoolean("lock",true).apply();
            home=(MainActivity)runner.startActivitySync(new Intent(app,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            waitFor("locked",()->home.guard.blocked()&&lookup("잠금 해제")!=null
                &&home.findViewById(android.R.id.content).getVisibility()==View.INVISIBLE);
            report.putBoolean("locked",true);
            ui(home::finish);
            report.putString("verified","privacy");
        }finally{
            if(!prefs.edit().remove("private").remove("wipe").remove("lock").commit())throw new IOException("test settings");
            ui(()->{if(browser!=null&&!browser.isFinishing()&&browser.privacy!=null)browser.closeAll();});
        }
    }
    void network()throws Exception{
        var app=runner.getTargetContext();
        browser=(BrowserActivity)runner.startActivitySync(new Intent(app,BrowserActivity.class)
            .putExtra("url",ORIGIN).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        try{
            waitFor("focus",browser::hasWindowFocus);
            ui(()->BrowserNetwork.change(true,()->{}));
            waitFor("enabled",BrowserNetwork::enabled);
            WebView web=browser.findViewById(R.id.browser_view);
            ui(()->web.loadUrl("https://example.com/?blackshield="+SystemClock.elapsedRealtime()));
            waitFor("tls",()->"Example Domain".equals(web.getTitle())&&web.getCertificate()!=null);
            String status=BrowserNetwork.status();
            if(status.contains("DNS 0")||status.contains("TLS 분할 0"))throw new IOException(status);
            report.putString("connected",status);
            ui(()->BrowserNetwork.change(false,()->{}));
            waitFor("off",()->BrowserNetwork.status().equals("꺼짐"));
            ui(()->BrowserNetwork.change(true,()->{}));
            waitFor("again",BrowserNetwork::enabled);
            for(int i=0;i<3;i++){
                if(i>0){
                    var ready=new CountDownLatch(1);
                    ui(()->BrowserNetwork.reconnect(ready::countDown));
                    if(!ready.await(8,TimeUnit.SECONDS))throw new IOException("reconnect");
                }
                String target="https://example.com/?repeat="+SystemClock.elapsedRealtime();
                ui(()->web.loadUrl(target));
                waitFor("tls",()->target.equals(web.getUrl())&&web.getProgress()==100&&
                    "Example Domain".equals(web.getTitle())&&web.getCertificate()!=null&&
                    !BrowserNetwork.status().contains("DNS 0")&&!BrowserNetwork.status().contains("TLS 분할 0"));
                press("브라우저 도구");
                waitFor("tools",()->lookup("쿠키 관리")!=null&&lookup("HTTPS 연결 보호 · 켜짐")!=null);
                press("HTTPS 연결 보호 · 켜짐");
                waitFor("panel",()->lookup("보호 연결 다시 시작")!=null);
                press("닫기");
                waitFor("back",browser::hasWindowFocus);
                report.putInt("repeat",i+1);
            }
            ui(browser::closeAll);
            waitFor("shutdown",()->BrowserNetwork.status().equals("꺼짐"));
            report.putString("verified","network");
        }finally{
            report.putString("state",BrowserNetwork.status());
            ui(()->{if(!browser.isFinishing())browser.closeAll();});
        }
    }
    void verify()throws Exception{
        var app=runner.getTargetContext();
        var lifecycle=new Application.ActivityLifecycleCallbacks(){
            public void onActivityResumed(Activity a){if(a instanceof MainActivity m)home=m;}
            public void onActivityCreated(Activity a,Bundle b){}
            public void onActivityStarted(Activity a){}
            public void onActivityPaused(Activity a){}
            public void onActivityStopped(Activity a){}
            public void onActivitySaveInstanceState(Activity a,Bundle b){}
            public void onActivityDestroyed(Activity a){}
        };
        ((Application)app.getApplicationContext()).registerActivityLifecycleCallbacks(lifecycle);
        home=(MainActivity)runner.startActivitySync(new Intent(app,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        try{
            waitFor("home",()->home.hasWindowFocus());
            themes();
            ui(()->home.openBrowser(ORIGIN+"start"));
            waitFor("open",()->(browser=BrowserActivity.active(home))!=null&&browser.hasWindowFocus());
            ui(()->{
                WebView first=browser.findViewById(R.id.browser_view);
                View full=new View(browser);
                boolean[] hidden={false};
                first.getWebChromeClient().onShowCustomView(full,()->hidden[0]=true);
                if(!full.getKeepScreenOn()||full.getParent()==null)throw new AssertionError("fullscreen");
                browser.getOnBackPressedDispatcher().onBackPressed();
                if(!hidden[0]||full.getParent()!=null||full.getKeepScreenOn())throw new AssertionError("restore");
                for(int i=1;i<6;i++)browser.openTab(ORIGIN+"page"+i,null);
                if(androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.MUTE_AUDIO)){
                    if(!androidx.webkit.WebViewCompat.isAudioMuted(first)||
                        androidx.webkit.WebViewCompat.isAudioMuted(browser.findViewById(R.id.browser_view)))throw new AssertionError("mute");
                    report.putBoolean("mute",true);
                }
                report.putBoolean("fullscreen",true);
            });
            waitFor("tabs",()->browser.tabCount()==6&&lookup("BlackShield")!=null);
            press("탭 목록");
            waitFor("tab-picker",()->lookup("열린 탭")!=null);
            ui(()->{
                View popup=lookup("열린 탭").getRootView();
                if(!find(popup,"127.0.0.1").performClick())throw new AssertionError("tab picker");
            });
            waitFor("tab-selected",()->browser.hasWindowFocus()&&lookup("열린 탭")==null);
            ui(()->{
                WebView resumed=browser.findViewById(R.id.browser_view);
                if(androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.MUTE_AUDIO)
                        &&androidx.webkit.WebViewCompat.isAudioMuted(resumed))throw new AssertionError("resume mute");
            });
            press("브라우저 내려두기");
            waitFor("home-again",()->home.hasWindowFocus()&&lookup("브라우저 전체 종료")!=null);
            receipt();
            press("브라우저");
            press("열린 탭 이어보기 · 6개");
            waitFor("resume",()->browser.hasWindowFocus()&&browser.tabCount()==6);
            report.putBoolean("resume",true);
            BrowserActivity old=browser;
            ui(old::recreate);
            waitFor("recreate",()->(browser=BrowserActivity.active(home))!=null&&browser!=old&&browser.hasWindowFocus()&&browser.tabCount()==6);
            report.putBoolean("restore",true);
            image();
            int before=browser.getResources().getConfiguration().orientation;
            ui(()->browser.setRequestedOrientation(before==2?1:0));
            waitFor("rotate",()->(browser=BrowserActivity.active(home))!=null&&browser.hasWindowFocus()&&browser.tabCount()==6&&browser.getResources().getConfiguration().orientation!=before);
            report.putBoolean("rotation",true);
            ui(()->browser.setRequestedOrientation(before==2?0:1));
            waitFor("rotate-back",()->(browser=BrowserActivity.active(home))!=null&&browser.hasWindowFocus()&&browser.tabCount()==6&&browser.getResources().getConfiguration().orientation==before);
            press("브라우저 내려두기");
            waitFor("home-last",()->home.hasWindowFocus());
            press("브라우저 전체 종료");
            waitFor("close",()->BrowserActivity.active(home)==null&&lookup("브라우저 전체 종료")==null);
            report.putString("verified","browser");
        }finally{
            ((Application)app.getApplicationContext()).unregisterActivityLifecycleCallbacks(lifecycle);
            ui(()->{
                BrowserActivity active=BrowserActivity.active(home);
                if(active!=null)active.closeAll();
                home.finish();
            });
        }
    }
}
