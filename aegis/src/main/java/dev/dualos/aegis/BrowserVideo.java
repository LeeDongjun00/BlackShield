package dev.dualos.aegis;

import android.app.Activity;
import android.content.pm.ActivityInfo;
import android.view.*;
import android.webkit.*;
import androidx.webkit.*;

final class BrowserVideo {
    private final Activity host;
    private View custom;
    private WebChromeClient.CustomViewCallback callback;
    private int orientation;
    private boolean status, navigation;
    private WebView active;
    private int epoch;
    private static final String PLAYING="Array.from(document.querySelectorAll('video')).some(v=>!v.paused&&!v.ended&&v.readyState>=2)";
    BrowserVideo(Activity host){this.host=host;}
    void show(View view,WebChromeClient.CustomViewCallback done){
        if(custom!=null||view.getParent()!=null){done.onCustomViewHidden();return;}
        orientation=host.getRequestedOrientation();
        Window window=host.getWindow();
        var insets=window.getDecorView().getRootWindowInsets();
        status=insets==null||insets.isVisible(WindowInsets.Type.statusBars());
        navigation=insets==null||insets.isVisible(WindowInsets.Type.navigationBars());
        custom=view;
        callback=done;
        window.addContentView(view,new ViewGroup.LayoutParams(-1,-1));
        view.setBackgroundColor(android.graphics.Color.BLACK);
        view.setKeepScreenOn(true);
        window.getInsetsController().hide(WindowInsets.Type.systemBars());
        host.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
    }
    boolean fullscreen(){return custom!=null;}
    boolean hide(){
        if(custom==null)return false;
        View old=custom;
        var done=callback;
        custom=null;callback=null;
        old.setKeepScreenOn(false);
        if(old.getParent() instanceof ViewGroup parent)parent.removeView(old);
        var controller=host.getWindow().getInsetsController();
        if(status)controller.show(WindowInsets.Type.statusBars());
        if(navigation)controller.show(WindowInsets.Type.navigationBars());
        host.setRequestedOrientation(orientation);
        done.onCustomViewHidden();
        return true;
    }
    void focus(WebView web,boolean visible){
        if(WebViewFeature.isFeatureSupported(WebViewFeature.MUTE_AUDIO))WebViewCompat.setAudioMuted(web,!visible);
        if(!visible){
            if(web==active){epoch++;active=null;hide();}
            web.setKeepScreenOn(false);
            web.evaluateJavascript("document.querySelectorAll('video,audio').forEach(v=>v.pause())",null);
            web.onPause();
        }else if(web!=active){
            active=web;web.onResume();poll(web,++epoch);
        }
    }
    private void poll(WebView web,int id){
        if(id!=epoch)return;
        web.evaluateJavascript(PLAYING,result->{
            if(id!=epoch)return;
            web.setKeepScreenOn("true".equals(result));
            web.postDelayed(()->poll(web,id),1500);
        });
    }
}
