package dev.dualos.aegis;

import android.app.Dialog;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.view.WindowInsets;
import android.webkit.*;
import android.widget.*;
import androidx.activity.OnBackPressedCallback;
import java.io.IOException;

public final class BrowserActivity extends Surface {
    private static final int MAX_TABS=6;
    static boolean allowed(String url){
        if(url==null)return false;
        try{Vault.address(url);return true;}catch(IOException ignored){return false;}
    }
    private static java.lang.ref.WeakReference<BrowserActivity> running=new java.lang.ref.WeakReference<>(null);
    private final java.util.ArrayList<Tab> tabs=new java.util.ArrayList<>();
    private final java.util.Map<String,String> autoTranslate=new java.util.HashMap<>();
    private Tab current;
    BrowserPrivacy privacy;
    private boolean foreground;
    private final BrowserNetwork.Monitor monitor=new BrowserNetwork.Monitor();
    private final BrowserVideo video=new BrowserVideo(this);
    private final java.util.Set<String> compatible=new java.util.HashSet<>();
    private Intent downloadResult;
    private boolean returning;
    private LinearLayout content;
    private TextView count;
    private final BrowserFilter.Session settings=new BrowserFilter.Session();

    static BrowserActivity active(MainActivity home){
        BrowserActivity b=running.get();
        return b!=null&&b.getApplication()==home.getApplication()&&!b.isFinishing()&&!b.isDestroyed()&&b.getTaskId()==home.getTaskId()?b:null;
    }
    int tabCount(){return tabs.size();}
    void networkRecovered(){
        if(foreground&&current!=null&&current.failedGet!=null&&BrowserNetwork.enabled())current.retry();
    }
    void refreshNetwork(){
        if(current!=null)current.retry();
    }
    void closeAll(){
        BrowserNetwork.exit(this);
        running.clear();
        returning=false;downloadResult=null;
        for(Tab tab:tabs)tab.destroy();
        tabs.clear();current=null;privacy.finish(this);
        finish();
    }
    boolean returning(){return returning;}
    Intent takeDownload(){
        returning=false;
        Intent result=downloadResult;downloadResult=null;return result;
    }
    private void minimize(){
        if(returning||current==null)return;
        returning=true;
        startActivity(new Intent(this,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT));
    }
    @Override protected void onNewIntent(Intent intent){
        super.onNewIntent(intent);
        returning=false;
        String url=BrowserPrivacy.take(intent);
        if(allowed(url))openTab(url,null);
    }
    @Override public void onCreate(Bundle saved){
        super.onCreate(saved);
        boolean hidden=BrowserPrivacy.enabled(this);
        if(BrowserPrivacy.clearing()||hidden&&!BrowserPrivacy.supported()){
            Toast.makeText(this,hidden?"비공개 모드를 시작할 수 없습니다.":"데이터 삭제 후 다시 열어 주세요.",Toast.LENGTH_LONG).show();
            finish();return;
        }
        BrowserPrivacy.sweep();
        privacy=new BrowserPrivacy(hidden);
        if(hidden&&saved!=null){finish();return;}
        monitor.start(this);
        AdUpdates.start(getApplicationContext());
        running=new java.lang.ref.WeakReference<>(this);
        LinearLayout frame=box(false);
        frame.setBackgroundColor(BG);
        frame.setOnApplyWindowInsetsListener((v,in)->{
            var a=in.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());
            v.setPadding(a.left,a.top,a.right,a.bottom);return in;
        });
        LinearLayout header=box(true);pad(header,12,0);
        crest(header,28);gap(header,7);
        weight(header,label(hidden?"BlackShield · 비공개":"BlackShield",16,FG,true));
        header.addView(tool(R.drawable.ic_plus,"새 탭",()->address(true)),d(44),d(46));
        count=label("",14,ACCENT,true);count.setGravity(android.view.Gravity.CENTER);
        count.setContentDescription("탭 목록");
        touch(count,WELL,LINE,12,this::listTabs);
        header.addView(count,d(42),d(36));
        header.addView(tool(R.drawable.ic_tray,"브라우저 내려두기",this::minimize),d(44),d(46));
        add(frame,header,0);
        content=box(false);frame.addView(content,new LinearLayout.LayoutParams(-1,0,1));
        setContentView(frame);
        getOnBackPressedDispatcher().addCallback(this,new OnBackPressedCallback(true){
            @Override public void handleOnBackPressed(){if(!video.hide()&&current!=null)current.back();}
        });
        if(saved!=null){
            var sites=saved.getStringArrayList("videoSites");
            if(sites!=null)compatible.addAll(sites);
            int size=Math.min(MAX_TABS,saved.getInt("tabs"));
            for(int i=0;i<size;i++){
                Bundle state=saved.getBundle("tab"+i);
                if(state!=null&&allowed(state.getString("url")))openTab(state.getString("url"),state);
            }
            int index=saved.getInt("active");
            if(index>=0&&index<tabs.size())activate(tabs.get(index));
        }
        if(tabs.isEmpty()){
            String url=BrowserPrivacy.take(getIntent());
            if(!allowed(url)){finish();return;}
            openTab(url,null);
        }
    }
    private void address(boolean fresh){
        if(current==null)return;
        sheet(fresh?"새 탭":"주소 이동","",(b,d)->{
            EditText input=new EditText(this);
            input.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);input.setSaveEnabled(false);
            input.setSingleLine();input.setHint("사이트 주소 입력");
            input.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_URI);
            input.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_GO|android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
            if(!fresh){input.setText(current.addressText());input.selectAll();}
            Runnable go=()->{
                String value=input.getText().toString().trim();
                if(!value.isEmpty()&&!value.contains(":"))value="https://"+value;
                if(!allowed(value)){input.setError("HTTPS 주소를 입력하세요.");return;}
                d.dismiss();
                if(fresh)openTab(value,null);else current.enter(value);
            };
            input.setOnEditorActionListener((v,action,event)->{if(action!=android.view.inputmethod.EditorInfo.IME_ACTION_GO)return false;go.run();return true;});
            add(b,input,10);add(b,button("열기",R.drawable.ic_globe,true,go),14);
        });
    }
    void openTab(String url,Bundle state){
        if(!allowed(url))return;
        if(tabs.size()>=MAX_TABS){Toast.makeText(this,"탭을 하나 닫아 주세요. 최대 6개까지 열 수 있어요.",Toast.LENGTH_SHORT).show();return;}
        Tab tab=new Tab(url,state);tabs.add(tab);activate(tab);
    }
    private void activate(Tab tab){
        if(current!=null&&current!=tab){current.policy.cancelClick();video.focus(current.web,false);content.removeAllViews();}
        current=tab;
        if(tab.frame.getParent()==null)content.addView(tab.frame,-1,-1);
        video.focus(tab.web,foreground);tab.translation.resume();
        count.setText(String.valueOf(tabs.size()));
    }
    private void close(Tab tab){
        if(tabs.size()==1){closeAll();return;}
        int pos=tabs.indexOf(tab);
        tabs.remove(tab);
        if(tab==current)activate(tabs.get(Math.min(pos,tabs.size()-1)));
        tab.destroy();count.setText(String.valueOf(tabs.size()));
    }
    private void listTabs(){
        sheet("열린 탭","",(b,d)->{
            for(Tab tab:tabs){
                LinearLayout row=box(true);
                String title=tab.filter.currentHost();
                TextView text=label(title+(tab.pending.isEmpty()?"":" · 보류 "+tab.pending.size()),15,tab==current?ACCENT:FG,true);
                text.setMaxLines(2);text.setMinHeight(d(50));pad(text,10,4);
                touch(text,tab==current?WELL:PANEL,0,12,()->{d.dismiss();activate(tab);});
                weight(row,text);row.addView(tool(R.drawable.ic_close,title+" 탭 닫기",()->{d.dismiss();close(tab);}),d(48),d(48));
                add(b,row,6);
            }
            add(b,button("새 탭",R.drawable.ic_plus,false,()->{d.dismiss();address(true);}),14);
        });
    }
    @Override protected void onResume(){super.onResume();if(!guard.blocked())onUnlocked();}
    @Override void onUnlocked(){foreground=true;if(current!=null){video.focus(current.web,true);current.translation.resume();}}
    @Override protected void onPause(){foreground=false;if(current!=null){current.policy.cancelClick();video.focus(current.web,false);}super.onPause();}
    @Override protected void onSaveInstanceState(Bundle state){
        super.onSaveInstanceState(state);
        if(privacy==null||privacy.hidden())return;
        state.putStringArrayList("videoSites",new java.util.ArrayList<>(compatible));
        state.putInt("tabs",tabs.size());state.putInt("active",tabs.indexOf(current));
        for(int i=0;i<tabs.size();i++){
            Tab tab=tabs.get(i);
            Bundle saved=new Bundle();
            tab.filter.save(saved);
            saved.putString("url",tab.addressText());
            Bundle history=new Bundle();
            tab.web.saveState(history);
            var parcel=android.os.Parcel.obtain();
            try{parcel.writeBundle(history);if(parcel.dataSize()<64000)saved.putBundle("history",history);}
            finally{parcel.recycle();}
            saved.putInt("scroll",tab.web.getScrollY());
            state.putBundle("tab"+i,saved);
        }
    }
    @Override protected void onDestroy(){
        monitor.stop();
        if(running.get()==this){running.clear();if(isFinishing())BrowserNetwork.exit(this);}
        for(Tab tab:tabs)tab.destroy();
        tabs.clear();current=null;
        if(privacy!=null&&(privacy.hidden()||isFinishing()))privacy.finish(this);
        super.onDestroy();
    }
    void galleryOpened(WebView source){if(current!=null&&current.web==source)current.galleryOpened=true;}
    private final class Tab {
        private WebView web;
        private TextView host;
        private Dialog prompt;
        private BrowserFilter filter;
        private ImageView shield,tools;
        private final BrowserTranslation translation;
        private final BrowserPolicy policy=new BrowserPolicy();
        private final java.util.ArrayDeque<Pending> pending=new java.util.ArrayDeque<>();
        private LinearLayout notice;
        private String lastAddress,failedGet;
        private boolean failed;
        private String addressText(){
            if(failedGet!=null)return failedGet;
            String url=web.getUrl();
            return allowed(url)?url:lastAddress;
        }
        private String requestedOrigin;
        private void enter(String url){
            requestedOrigin=privacy.hidden()?null:url;
            clearNotice();
            lastAddress=url;failedGet=null;failed=false;
            policy.entered(url,android.os.SystemClock.elapsedRealtime());
            web.loadUrl(url);
        }
        private void retry(){
            if(failedGet!=null){enter(failedGet);return;}
            if(failed)return;
            if(!allowed(web.getUrl())){enter(lastAddress);return;}
            clearNotice();
            policy.cancelClick();web.reload();
        }
        private void clearNotice(){
            if(notice!=null){frame.removeView(notice);notice=null;}
        }
        private void showNotice(String message,String action,Runnable accept){
            clearNotice();
            LinearLayout row=box(true);
            notice=row;
            row.setBackgroundColor(PANEL);pad(row,10,4);
            TextView text=label(message,13,FG,false);
            text.setMaxLines(2);text.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
            weight(row,text);
            TextView allow=label(action,14,ACCENT,true);
            pad(allow,10,12);
            touch(allow,WELL,LINE,12,()->{
                if(notice!=row||current!=this||!foreground||returning)return;
                clearNotice();accept.run();
            });
            row.addView(allow);
            row.addView(tool(R.drawable.ic_close,"안내 닫기",this::clearNotice),d(44),d(44));
            add(frame,row,0);
        }
        private boolean galleryOpened;

        private static final String DENY_NOTIFICATIONS="""
            (() => {
              if (typeof Notification === 'undefined') return;
              try {
                Object.defineProperty(Notification,'requestPermission',{value: callback => {
                  if (typeof callback === 'function') callback('denied');
                  return Promise.resolve('denied');
                }});
              } catch {}
            })()
            """;

        private void openTools(){
            String address=web.getUrl();
            if(failed||!allowed(address))address=null;
            new BrowserTools(BrowserActivity.this,web,filter,address,this::downloads,this::showFilter,translation).show(!pending.isEmpty());
        }
        private record Pending(String source,String url,String agent,String disposition,String mime,long length){}
        private void downloads(){
            sheet("다운로드 보호",pending.isEmpty()?"직접 누른 파일은 격리 확인창을 엽니다. 자동 요청은 탭마다 최대 10건까지 보류합니다.":"직접 확인한 파일만 격리함에 받으세요.",(b,d)->{
                for(Pending p:pending){
                    String name=Inspector.clean(URLUtil.guessFileName(p.url,p.disposition,p.mime));
                    TextView text=label(name+"\n"+android.net.Uri.parse(p.url).getHost(),15,FG,true);
                    pad(text,12,12);text.setMaxLines(4);
                    touch(text,WELL,0,14,()->{
                        d.dismiss();pending.remove(p);if(pending.isEmpty())tools.setColorFilter(ACCENT);
                        if(current==this&&p.source!=null&&p.source.equals(web.getUrl()))confirm(p.url,p.agent,p.disposition,p.mime,p.length);
                    });
                    add(b,text,10);
                }
                if(!pending.isEmpty())add(b,deleteButton("보류 요청 비우기",()->{pending.clear();tools.setColorFilter(ACCENT);d.dismiss();}),14);
            });
        }
        private boolean videoActive(){return video.fullscreen()||web.getKeepScreenOn();}
        private void downloadRequest(String url,String agent,String disposition,String mime,long length){
            if(!allowed(url)||isDestroyed()||isFinishing()||current!=this||!foreground||returning)return;
            if(policy.consume(url,android.os.SystemClock.elapsedRealtime())&&!videoActive()){
                confirm(url,agent,disposition,mime,length);return;
            }
            if(pending.isEmpty())Toast.makeText(BrowserActivity.this,"다운로드 보류 · 도구에서 확인하세요.",Toast.LENGTH_SHORT).show();
            if(pending.size()==10)pending.removeLast();
            pending.addFirst(new Pending(web.getUrl(),url,agent,disposition,mime,length));
            tools.setColorFilter(AMBER);
        }
        private boolean navigate(WebView v,WebResourceRequest request){
            String raw=request.getUrl().toString();
            if(!allowed(raw)){if(request.isForMainFrame())policy.cancelClick();return true;}
            if(!request.isForMainFrame())return false;
            if(current!=this||!foreground||returning)return true;
            boolean clean=getSharedPreferences("browser",0).getBoolean("clean",false);
            boolean gesture=request.hasGesture()&&!request.isRedirect();
            boolean get="GET".equalsIgnoreCase(request.getMethod());
            String target=clean&&gesture&&get?BrowserPolicy.clean(raw):raw;
            String destination=request.getUrl().getHost();
            if(filter.blockNavigation(destination)){
                policy.cancelClick();
                filter.blocked.incrementAndGet();
                return true;
            }
            String source=v.getUrl();
            String current=filter.currentHost();
            long now=android.os.SystemClock.elapsedRealtime();
            if(gesture)policy.endEntry();
            boolean following=!gesture&&get&&request.isRedirect()&&policy.followRedirect(target,now);
            if(!following)policy.cancelClick();
            boolean entered=!gesture&&get&&policy.fromAddress(target,request.isRedirect(),now);
            if(!entered&&BrowserPolicy.ask(current,destination,gesture||following,filter.strong(current))){
                policy.cancelClick();
                if(!get)return true;
                if(notice!=null)return true;
                showNotice("외부 이동 차단 · "+destination,"이번만 이동",()->{
                    if(!java.util.Objects.equals(source,v.getUrl()))return;
                    policy.clicked(target,android.os.SystemClock.elapsedRealtime());
                    v.loadUrl(target);
                });
                return true;
            }
            if(gesture&&get)policy.clicked(target,now);
            if(!target.equals(raw)){v.loadUrl(target);return true;}
            return false;
        }
        private static final String HIDE_ADS="""
            (() => {
              if (!document.head || document.getElementById('blackshield-ad-style')) return;
              const style = document.createElement('style');
              style.id = 'blackshield-ad-style';
              style.textContent = 'ins.adsbygoogle, [data-ad-client][data-ad-slot], div[id^="div-gpt-ad-"], iframe[id^="google_ads_iframe_"], iframe[src*="//googleads.g.doubleclick.net/"], .ad-banner, .advertisement, .ad-slot {display:none!important}';
              document.head.appendChild(style);
            })()
            """;

        private void updateShield(String domain){
            boolean active=filter.enabled(domain);
            shield.setAlpha(active?1f:0.45f);
            shield.setColorFilter(active?ACCENT:MUTED);
            shield.setContentDescription(active?"광고 차단 켜짐":"광고 차단 꺼짐");
        }

        private void showFilter(){
            String address=web.getUrl();
            if(!allowed(address))return;
            String domain=android.net.Uri.parse(address).getHost();
            boolean active=filter.enabled(domain);
            sheet("광고 차단",domain+"  ·  "+(active?"켜짐":"꺼짐")+"\n이번 브라우저에서 차단한 요청 "+filter.blocked.get()+"건\n\n페이지가 제대로 열리지 않으면 이 사이트에서 차단을 꺼 보세요. 브라우저를 닫으면 초기화됩니다.",(body,dialog)->{
                add(body,button(active?"이 사이트에서 끄기":"이 사이트에서 켜기",R.drawable.ic_filter,true,()->{
                    dialog.dismiss();
                    if(!address.equals(web.getUrl()))return;
                    filter.toggle(domain);
                    updateShield(domain);
                    policy.cancelClick();web.reload();
                }),16);
                add(body,label("기본은 자동 외부 이동을 확인합니다. 강력은 직접 누른 외부 링크도 확인하고 추가 광고 영역을 숨깁니다.",14,MUTED,false),16);
                String key=BrowserFilter.normalize(domain);
                add(body,label("영상 호환 모드는 이 사이트에서 광고 영역 숨김만 중지합니다. 광고 서버 차단은 유지됩니다.",14,MUTED,false),14);
                add(body,button(compatible.contains(key)?"영상 호환 모드 끄기":"영상 호환 모드 켜기",0,false,()->{
                    dialog.dismiss();
                    if(!address.equals(web.getUrl()))return;
                    if(!compatible.remove(key))compatible.add(key);
                    for(Tab tab:tabs)if(key.equals(tab.filter.currentHost())){tab.policy.cancelClick();tab.web.reload();}
                }),10);
                boolean strong=filter.strong(domain);
                add(body,button(strong?"기본 모드 적용":"강력 모드 적용",R.drawable.ic_filter,false,()->{
                    dialog.dismiss();
                    if(!address.equals(web.getUrl()))return;
                    filter.setStrong(domain,!strong);
                    updateShield(domain);
                    policy.cancelClick();web.reload();
                }),10);
                var prefs=getSharedPreferences("browser",0);
                Switch auto=new Switch(BrowserActivity.this);
                auto.setText("AdAway 목록 자동 갱신");auto.setMinHeight(d(48));
                auto.setChecked(prefs.getBoolean("updates",false));
                auto.setOnCheckedChangeListener((v,on)->{
                    prefs.edit().putBoolean("updates",on).apply();
                    AdUpdates.start(getApplicationContext());
                });
                add(body,auto,14);
                add(body,label("켜면 브라우저를 열 때 주 1회 GitHub에서 목록을 가져옵니다. 실패 시 기존 목록을 사용합니다.",13,MUTED,false),4);
                add(body,label("AdAway default blocklist · Kicelo, Dominik Schuermann 및 기여자 · CC BY 3.0",12,MUTED,false),16);
            });
        }

        final LinearLayout frame=box(false);
        int scroll;
        Tab(String url,Bundle saved){
            lastAddress=url;
            LinearLayout bar=box(true);
            bar.addView(tool(R.drawable.ic_back,"뒤로",this::back),d(48),d(48));
            host=label("",15,FG,true);host.setSingleLine();host.setEllipsize(android.text.TextUtils.TruncateAt.END);
            host.setContentDescription("주소 변경");host.setOnClickListener(v->address(false));weight(bar,host);
            filter=new BrowserFilter(getAssets(),settings);
            shield=tool(R.drawable.ic_filter,"광고 차단 켜짐",this::showFilter);
            tools=tool(R.drawable.ic_apps,"브라우저 도구",this::openTools);
            tools.setColorFilter(ACCENT);
            bar.addView(tools,d(48),d(48));
            bar.addView(shield,d(48),d(48));
            bar.addView(tool(R.drawable.ic_bookmark,"현재 사이트 저장",this::saveSite),d(48),d(48));
            bar.addView(tool(R.drawable.ic_close,"현재 탭 닫기",()->close(this)),d(48),d(48));add(frame,bar,0);
            ProgressBar progress=new ProgressBar(BrowserActivity.this,null,android.R.attr.progressBarStyleHorizontal);
            frame.addView(progress,-1,d(3));
            web=new WebView(BrowserActivity.this);privacy.configure(web);web.setId(R.id.browser_view);web.setSaveEnabled(false);
            translation=new BrowserTranslation(BrowserActivity.this,web,frame,()->current==this&&foreground&&!returning,autoTranslate);
            FrameLayout viewport=new FrameLayout(BrowserActivity.this);
            viewport.addView(web,new FrameLayout.LayoutParams(-1,-1));
            frame.addView(viewport,new LinearLayout.LayoutParams(-1,0,1));
            WebSettings settings=web.getSettings();
            settings.setAllowFileAccess(false);settings.setAllowContentAccess(false);
            settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
            settings.setSafeBrowsingEnabled(true);settings.setJavaScriptEnabled(true);settings.setDomStorageEnabled(true);
            settings.setSupportMultipleWindows(true);settings.setJavaScriptCanOpenWindowsAutomatically(false);

            web.setWebChromeClient(new WebChromeClient(){
                @Override public void onShowCustomView(View view,CustomViewCallback done){
                    if(current==Tab.this&&foreground&&!returning)video.show(view,done);
                    else done.onCustomViewHidden();
                }
                @Override public void onHideCustomView(){if(current==Tab.this)video.hide();}
                @Override public boolean onCreateWindow(WebView v,boolean dialog,boolean gesture,android.os.Message msg){return false;}
                @Override public void onPermissionRequest(PermissionRequest request){request.deny();}
                @Override public void onProgressChanged(WebView view,int value){
                    progress.setProgress(value);progress.setVisibility(value==100?View.INVISIBLE:View.VISIBLE);
                }
            });
            web.setWebViewClient(new WebViewClient(){
                @Override public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest r){
                    return navigate(v,r);
                }
                @Override public WebResourceResponse shouldInterceptRequest(WebView v,WebResourceRequest r){
                    String scheme=r.getUrl().getScheme();
                    if(!"https".equalsIgnoreCase(scheme) && !"http".equalsIgnoreCase(scheme))return null;
                    if(!filter.blockRequest(r.getUrl().getHost()))return null;
                    filter.blocked.incrementAndGet();
                    return new WebResourceResponse("text/plain","UTF-8",403,"Blocked",
                        java.util.Collections.singletonMap("Cache-Control","no-store"),
                        new java.io.ByteArrayInputStream(new byte[0]));
                }
                @Override public void onPageCommitVisible(WebView v,String location){policy.cancelClick();}
                @Override public void onPageFinished(WebView v,String location){
                    if(location==null || !location.equals(v.getUrl()))return;
                    if(!failed)policy.endEntry();
                    if(!failed&&allowed(location)){
                        translation.loaded(location);
                        if(requestedOrigin!=null&&BrowserShortcuts.sameSite(requestedOrigin,location))
                            new BrowserShortcuts(BrowserActivity.this).visit(location);
                    }
                    requestedOrigin=null;
                    if(scroll>0){int y=scroll;scroll=0;v.post(()->v.scrollTo(0,y));}
                    v.evaluateJavascript(DENY_NOTIFICATIONS,null);
                    String domain=android.net.Uri.parse(location).getHost();
                    if(filter.enabled(domain)&&!compatible.contains(BrowserFilter.normalize(domain)))
                        v.evaluateJavascript(filter.strong(domain)
                            ?HIDE_ADS.replace(".ad-slot {",".ad-slot, .sponsored, [id^=\"ad-container-\"], [data-ad-unit] {")
                            :HIDE_ADS,null);
                }
                @Override public void onPageStarted(WebView v,String location,android.graphics.Bitmap icon){
                    translation.reset();
                    if(current==Tab.this)video.hide();
                    if(!allowed(location))return;
                    String domain=android.net.Uri.parse(location).getHost();
                    lastAddress=location;failed=false;failedGet=null;
                    clearNotice();
                    galleryOpened=false;
                    pending.clear();
                    tools.setColorFilter(ACCENT);
                    host.setText(domain);
                    filter.start(domain);
                    updateShield(domain);
                }
                @Override public void onReceivedError(WebView v,WebResourceRequest r,WebResourceError e){
                    if(!r.isForMainFrame()||isFinishing()||isDestroyed()||!tabs.contains(Tab.this))return;
                    String url=r.getUrl().toString();
                    if(!allowed(url))return;
                    failed=true;requestedOrigin=null;policy.endEntry();policy.cancelClick();
                    failedGet="GET".equalsIgnoreCase(r.getMethod())?url:null;
                    if(failedGet==null){Toast.makeText(BrowserActivity.this,R.string.browser_error,Toast.LENGTH_LONG).show();return;}
                    String why=switch(e.getErrorCode()){
                        case ERROR_HOST_LOOKUP -> "주소 조회 실패";
                        case ERROR_TIMEOUT -> "연결 시간 초과";
                        case ERROR_FAILED_SSL_HANDSHAKE -> "보안 연결 실패";
                        default -> "페이지 연결 실패";
                    };
                    showNotice(why+" · 보호 "+BrowserNetwork.label(),"다시 시도",Tab.this::retry);
                }
            });
            web.setDownloadListener(this::downloadRequest);
            web.setOnLongClickListener(view->{
                WebView.HitTestResult hit=web.getHitTestResult();
                if(hit==null||current!=this||!foreground)return false;
                int type=hit.getType();
                if(type!=WebView.HitTestResult.IMAGE_TYPE&&type!=WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE)return false;
                String image=hit.getExtra();
                if(!allowed(image))return false;
                confirm(image,web.getSettings().getUserAgentString(),null,"image/*",-1);
                return true;
            });
            if(saved!=null){filter.restore(saved);scroll=saved.getInt("scroll");}
            Bundle history=saved==null?null:saved.getBundle("history");
            if(history==null||web.restoreState(history)==null){
                filter.start(android.net.Uri.parse(url).getHost());
                enter(url);
            }
            host.setText(filter.currentHost());
            updateShield(filter.currentHost());
        }
        private void back(){
            if(notice!=null){clearNotice();return;}
            if(!galleryOpened){pageBack();return;}
            String address=web.getUrl();
            web.evaluateJavascript("document.dispatchEvent(new Event('blackshield-back',{cancelable:true}))",result->{
                if(isDestroyed()||isFinishing()||current!=this||!java.util.Objects.equals(address,web.getUrl()))return;
                if("false".equals(result))return;
                galleryOpened=false;
                pageBack();
            });
        }
        private void pageBack(){policy.cancelClick();if(web.canGoBack())web.goBack();else minimize();}
        private void saveSite(){
            String address=web.getUrl();
            if(!allowed(address))return;
            try{
                var site=Vault.address(address);
                sheet("현재 사이트 저장",site.toString(),(body,dialog)->
                    add(body,button("사이트 저장",R.drawable.ic_bookmark,true,()->{
                        boolean added=new SavedSites(BrowserActivity.this).add(site);
                        Toast.makeText(BrowserActivity.this,added?"사이트를 저장했습니다.":"이미 저장한 주소입니다.",Toast.LENGTH_SHORT).show();
                        dialog.dismiss();
                    }),16));
            }catch(IOException e){Toast.makeText(BrowserActivity.this,R.string.unsupported_link,Toast.LENGTH_SHORT).show();}
        }
        private void confirm(String url,String agent,String disposition,String mime,long length){
            if(isFinishing()||isDestroyed()||(prompt!=null&&prompt.isShowing()))return;
            if(!allowed(url)){Toast.makeText(BrowserActivity.this,R.string.unsupported_link,Toast.LENGTH_LONG).show();return;}
            String page=privacy.hidden()?null:web.getUrl();
            String name=Inspector.clean(URLUtil.guessFileName(url,disposition,mime));
            String detail=(privacy.hidden()?"직접 받은 파일과 수신 정보는 격리함에 남습니다.\n":"")+name+"\n"+android.net.Uri.parse(url).getHost()+(length>0?"  ·  "+MainActivity.bytes(length):"");
            prompt=sheet(getString(R.string.download_detected),detail,(b,dialog)->{
                CheckBox game=new CheckBox(BrowserActivity.this);game.setText("설치 파일·스크립트 수신 제한");game.setTextColor(FG);
                game.setChecked(!name.toLowerCase(java.util.Locale.ROOT).endsWith(".apk"));add(b,game,8);
                add(b,button(getString(R.string.capture),R.drawable.ic_down,true,()->{
                downloadResult=new Intent().putExtra("url",url).putExtra("page",page).putExtra("agent",agent)
                    .putExtra("game",game.isChecked()).putExtra("expectedName",name);
                dialog.dismiss();minimize();
            }),16);});
        }
        void destroy(){
            translation.reset();
            video.focus(web,false);
            if(prompt!=null)prompt.dismiss();
            clearNotice();
            pending.clear();web.stopLoading();web.setDownloadListener(null);web.setWebViewClient(new WebViewClient());
            web.setWebChromeClient(null);((FrameLayout)web.getParent()).removeView(web);web.destroy();
        }
    }
}
