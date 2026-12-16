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
    private WebView web;
    private TextView host;
    private Dialog prompt;
    private BrowserFilter filter;
    private ImageView shield,tools;
    private final BrowserPolicy policy=new BrowserPolicy();
    private Runnable pendingDownload;
    private Dialog navigation;
    private boolean galleryOpened;
    void galleryOpened(){galleryOpened=true;}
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
        if(allowed(address))new BrowserTools(this,web,filter,address,this::downloads,this::showFilter).show(pendingDownload!=null);
    }
    private void downloads(){
        Runnable request=pendingDownload;
        if(request==null){
            sheet("다운로드 보호","직접 누른 링크는 격리 확인창을 엽니다. 자동 요청이나 출처를 확인하기 어려운 다운로드는 저장하지 않고 최근 한 건만 보류합니다.",(b,d)->{});
            return;
        }
        pendingDownload=null;
        tools.setColorFilter(ACCENT);
        request.run();
    }
    private void downloadRequest(String url,String agent,String disposition,String mime,long length){
        if(!allowed(url)||isDestroyed()||isFinishing())return;
        if(policy.consume(url,android.os.SystemClock.elapsedRealtime())){
            confirm(url,agent,disposition,mime,length);
            return;
        }
        if(pendingDownload==null)Toast.makeText(this,"다운로드 보류 · 도구에서 확인하세요.",Toast.LENGTH_SHORT).show();
        String source=web.getUrl();
        pendingDownload=()->{
            if(source!=null&&source.equals(web.getUrl()))confirm(url,agent,disposition,mime,length);
            else Toast.makeText(this,"페이지가 바뀌어 요청을 취소했어요.",Toast.LENGTH_SHORT).show();
        };
        tools.setColorFilter(AMBER);
    }
    private boolean navigate(WebView v,WebResourceRequest request){
        String target=request.getUrl().toString();
        if(!allowed(target))return true;
        if(!request.isForMainFrame())return false;
        String destination=request.getUrl().getHost();
        if(filter.blockNavigation(destination)){
            filter.blocked.incrementAndGet();
            return true;
        }
        String source=v.getUrl();
        String current=filter.currentHost();
        if(BrowserPolicy.ask(current,destination,request.hasGesture(),filter.strong(current))){
            if(navigation!=null&&navigation.isShowing())return true;
            if(!"GET".equalsIgnoreCase(request.getMethod()))return true;
            navigation=sheet("다른 사이트로 이동",current+"\n→ "+destination+"\n\n"+target,(b,d)->{
                add(b,button("이번만 이동",R.drawable.ic_route,true,()->{
                    d.dismiss();
                    if(!java.util.Objects.equals(source,v.getUrl()))return;
                    policy.clicked(target,android.os.SystemClock.elapsedRealtime());
                    v.loadUrl(target);
                }),16);
                add(b,button("현재 페이지 유지",0,false,d::dismiss),8);
            });
            return true;
        }
        if(request.hasGesture())policy.clicked(target,android.os.SystemClock.elapsedRealtime());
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
                web.reload();
            }),16);
            add(body,label("기본은 자동 외부 이동을 확인합니다. 강력은 직접 누른 외부 링크도 확인하고 추가 광고 영역을 숨깁니다.",14,MUTED,false),16);
            boolean strong=filter.strong(domain);
            add(body,button(strong?"기본 모드 적용":"강력 모드 적용",R.drawable.ic_filter,false,()->{
                dialog.dismiss();
                if(!address.equals(web.getUrl()))return;
                filter.setStrong(domain,!strong);
                updateShield(domain);
                web.reload();
            }),10);
            add(body,label("AdAway default blocklist · Kicelo, Dominik Schuermann 및 기여자 · CC BY 3.0",12,MUTED,false),16);
        });
    }

    static boolean allowed(String url) {
        if(url==null)return false;
        try { Vault.address(url); return true; } catch(IOException e){ return false; }
    }

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        String url=getIntent().getStringExtra("url");
        if(!allowed(url)){finish();return;}
        LinearLayout frame=box(false),bar=box(true);
        frame.setBackgroundColor(BG);
        frame.setOnApplyWindowInsetsListener((v,in)->{
            var a=in.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());
            v.setPadding(a.left,a.top,a.right,a.bottom);return in;
        });
        bar.addView(tool(R.drawable.ic_back,"뒤로",this::back),d(48),d(48));
        host=label("",15,FG,true);host.setSingleLine();host.setEllipsize(android.text.TextUtils.TruncateAt.END);
        weight(bar,host);
        filter=new BrowserFilter(getAssets());
        shield=tool(R.drawable.ic_filter,"광고 차단 켜짐",this::showFilter);
        tools=tool(R.drawable.ic_apps,"브라우저 도구",this::openTools);
        tools.setColorFilter(ACCENT);
        bar.addView(tools,d(48),d(48));
        bar.addView(shield,d(48),d(48));
        bar.addView(tool(R.drawable.ic_bookmark,"현재 사이트 저장",this::saveSite),d(48),d(48));
        bar.addView(tool(R.drawable.ic_close,"브라우저 닫기",this::finish),d(48),d(48));add(frame,bar,0);
        ProgressBar progress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
        frame.addView(progress,-1,d(3));
        web=new WebView(this);web.setId(R.id.browser_view);frame.addView(web,-1,-1);setContentView(frame);
        WebSettings settings=web.getSettings();
        settings.setAllowFileAccess(false);settings.setAllowContentAccess(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setSafeBrowsingEnabled(true);settings.setJavaScriptEnabled(true);settings.setDomStorageEnabled(true);
        settings.setSupportMultipleWindows(false);settings.setJavaScriptCanOpenWindowsAutomatically(false);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web,false);
        web.setWebChromeClient(new WebChromeClient(){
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
            @Override public void onPageFinished(WebView v,String location){
                if(location==null || !location.equals(v.getUrl()))return;
                v.evaluateJavascript(DENY_NOTIFICATIONS,null);
                String domain=android.net.Uri.parse(location).getHost();
                if(filter.enabled(domain))
                    v.evaluateJavascript(filter.strong(domain)
                        ?HIDE_ADS.replace(".ad-slot {",".ad-slot, .sponsored, [id^=\"ad-container-\"], [data-ad-unit] {")
                        :HIDE_ADS,null);
            }
            @Override public void onPageStarted(WebView v,String location,android.graphics.Bitmap icon){
                String domain=android.net.Uri.parse(location).getHost();
                if(navigation!=null)navigation.dismiss();
                galleryOpened=false;
                pendingDownload=null;
                tools.setColorFilter(ACCENT);
                host.setText(domain);
                filter.start(domain);
                updateShield(domain);
            }
            @Override public void onReceivedError(WebView v,WebResourceRequest r,WebResourceError e){
                if(r.isForMainFrame())Toast.makeText(BrowserActivity.this,R.string.browser_error,Toast.LENGTH_LONG).show();
            }
        });
        web.setDownloadListener(this::downloadRequest);
        getOnBackPressedDispatcher().addCallback(this,new OnBackPressedCallback(true){
            @Override public void handleOnBackPressed(){back();}
        });
        if(saved!=null)filter.restore(saved);
        if(saved==null || web.restoreState(saved)==null){
            filter.start(android.net.Uri.parse(url).getHost());
            web.loadUrl(url);
        }
        host.setText(filter.currentHost());
        updateShield(filter.currentHost());
    }
    private void back(){
        if(!galleryOpened){pageBack();return;}
        String address=web.getUrl();
        web.evaluateJavascript("document.dispatchEvent(new Event('blackshield-back',{cancelable:true}))",result->{
            if(isDestroyed()||isFinishing()||!java.util.Objects.equals(address,web.getUrl()))return;
            if("false".equals(result))return;
            galleryOpened=false;
            pageBack();
        });
    }
    private void pageBack(){if(web.canGoBack())web.goBack();else finish();}
    private void saveSite(){
        String address=web.getUrl();
        if(!allowed(address))return;
        try{
            var site=Vault.address(address);
            sheet("현재 사이트 저장",site.toString(),(body,dialog)->
                add(body,button("사이트 저장",R.drawable.ic_bookmark,true,()->{
                    boolean added=new SavedSites(this).add(site);
                    Toast.makeText(this,added?"사이트를 저장했습니다.":"이미 저장한 주소입니다.",Toast.LENGTH_SHORT).show();
                    dialog.dismiss();
                }),16));
        }catch(IOException e){Toast.makeText(this,R.string.unsupported_link,Toast.LENGTH_SHORT).show();}
    }
    private void confirm(String url,String agent,String disposition,String mime,long length){
        if(isFinishing()||isDestroyed()||(prompt!=null&&prompt.isShowing()))return;
        if(!allowed(url)){Toast.makeText(this,R.string.unsupported_link,Toast.LENGTH_LONG).show();return;}
        String page=web.getUrl();
        String name=Inspector.clean(URLUtil.guessFileName(url,disposition,mime));
        String detail=name+"\n"+android.net.Uri.parse(url).getHost()+(length>0?"  ·  "+MainActivity.bytes(length):"");
        prompt=sheet(getString(R.string.download_detected),detail,(b,dialog)->{
            CheckBox game=new CheckBox(this);game.setText("설치 파일·스크립트 수신 제한");game.setTextColor(FG);
            game.setChecked(!name.toLowerCase(java.util.Locale.ROOT).endsWith(".apk"));add(b,game,8);
            add(b,button(getString(R.string.capture),R.drawable.ic_down,true,()->{
            setResult(RESULT_OK,new Intent().putExtra("url",url).putExtra("page",page).putExtra("agent",agent)
                .putExtra("game",game.isChecked()).putExtra("expectedName",name));
            dialog.dismiss();finish();
        }),16);});
    }
    @Override protected void onSaveInstanceState(Bundle state){super.onSaveInstanceState(state);if(web!=null){filter.save(state);web.saveState(state);}}
    @Override protected void onDestroy(){
        if(web!=null){web.stopLoading();web.setDownloadListener(null);((android.view.ViewGroup)web.getParent()).removeView(web);web.destroy();}
        super.onDestroy();
    }
}
