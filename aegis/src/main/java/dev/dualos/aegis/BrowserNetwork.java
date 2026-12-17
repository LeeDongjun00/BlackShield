package dev.dualos.aegis;

import android.content.Context;
import android.net.*;
import android.widget.*;
import androidx.webkit.*;
import java.io.IOException;

final class BrowserNetwork {
    private static BrowserTunnel tunnel;
    private static boolean busy,closing;
    private static final android.os.Handler main=new android.os.Handler(android.os.Looper.getMainLooper());

    static boolean enabled(){return tunnel!=null&&!busy&&tunnel.live();}
    static String label(){
        if(busy)return "전환 중";
        if(tunnel==null)return "꺼짐";
        return tunnel.live()?"켜짐":"연결 중단";
    }
    static String status(){
        if(busy)return "전환 중";
        if(tunnel==null)return "꺼짐";
        if(!tunnel.live())return "연결 중단";
        return "켜짐 · DNS "+tunnel.resolved+" · TLS 분할 "+tunnel.split+" · 연결 실패 "+tunnel.failures+" "+tunnel.reason;
    }
    static boolean vpn(Context context){
        var cm=context.getSystemService(ConnectivityManager.class);
        var cap=cm.getNetworkCapabilities(cm.getActiveNetwork());
        return cap!=null&&cap.hasTransport(NetworkCapabilities.TRANSPORT_VPN);
    }
    static final class Monitor extends ConnectivityManager.NetworkCallback {
        private ConnectivityManager manager;
        private BrowserActivity activity;
        private Network previous;
        private boolean lost;
        void start(BrowserActivity a){
            activity=a;
            manager=a.getSystemService(ConnectivityManager.class);
            previous=manager.getActiveNetwork();
            manager.registerDefaultNetworkCallback(this,main);
        }
        void stop(){
            if(manager!=null)manager.unregisterNetworkCallback(this);
            manager=null;activity=null;
        }
        @Override public void onLost(Network network){
            if(activity!=null&&network.equals(previous))lost=true;
        }
        @Override public void onAvailable(Network network){
            if(activity==null)return;
            boolean changed=lost||previous!=null&&!network.equals(previous);
            previous=network;lost=false;
            if(changed&&enabled()){
                tunnel.resetConnections();
                activity.networkRecovered();
            }
        }
    }
    static void change(boolean enable,Runnable done){
        apply(enable,false,done);
    }
    static void reconnect(Runnable done){apply(true,true,done);}
    private static void apply(boolean enable,boolean replace,Runnable done){
        if(busy)return;
        if(!replace&&(enable?enabled():tunnel==null)){done.run();return;}
        BrowserTunnel previous=tunnel;
        busy=true;
        try{
            var proxy=ProxyController.getInstance();
            Runnable finish=()->{
                if(previous!=null)previous.close();
                if(!enable)tunnel=null;
                busy=false;
                if(closing){closing=false;change(false,done);}
                else done.run();
            };
            if(enable){
                tunnel=new BrowserTunnel();
                ProxyConfig config=new ProxyConfig.Builder()
                    .addProxyRule("http://127.0.0.1:"+tunnel.port()).removeImplicitRules().build();
                proxy.setProxyOverride(config,main::post,finish);
            }else proxy.clearProxyOverride(main::post,finish);
        }catch(IOException|RuntimeException e){
            if(enable&&tunnel!=previous){tunnel.close();tunnel=previous;}
            busy=false;done.run();
        }
    }
    static void exit(Context c){
        if(!c.getSharedPreferences("browser",0).getBoolean("stopNetwork",true))return;
        if(busy)closing=true;
        else if(tunnel!=null)change(false,()->{});
    }
    static void panel(BrowserActivity a){
        boolean available=WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE);
        boolean off=tunnel==null;
        var prefs=a.getSharedPreferences("browser",0);
        String warning=vpn(a)?"다른 VPN이 연결되어 있습니다. 함께 쓰면 연결에 실패할 수 있어요.\n\n":"";
        a.sheet("HTTPS 연결 보호",warning+status()+"\n\n이 앱의 웹뷰에만 적용합니다. 격리함 다운로드는 제외됩니다. Cloudflare 암호화 DNS와 TLS 첫 메시지 분할을 사용합니다. 국내 IP는 유지되며 사이트 이름을 완전히 숨기거나 접속을 보장하지 않습니다.\n\n공개 도메인과 IPv4 · 443 포트만 지원합니다. 같은 기기의 다른 앱도 로컬 포트에 접근할 수 있어요. 전환 후 현재 탭을 다시 엽니다.",(body,d)->{
            Switch stop=new Switch(a);
            stop.setText("브라우저 전체 종료 시 보호 끄기");
            stop.setChecked(prefs.getBoolean("stopNetwork",true));
            stop.setOnCheckedChangeListener((v,on)->prefs.edit().putBoolean("stopNetwork",on).apply());
            a.add(body,stop,14);
            if(!available||busy){
                a.add(body,a.label(available?"전환 중입니다.":"WebView 업데이트가 필요합니다.",14,a.MUTED,false),12);
                return;
            }
            if(!off)a.add(body,a.button("보호 연결 다시 시작",R.drawable.ic_route,true,()->{
                d.dismiss();
                BrowserTunnel old=tunnel;
                reconnect(()->{
                    if(a.isFinishing()||a.isDestroyed())return;
                    if(enabled()&&tunnel!=old)a.refreshNetwork();
                    else Toast.makeText(a,"보호 연결을 재시작하지 못했어요.",Toast.LENGTH_LONG).show();
                });
            }),12);
            a.add(body,a.button(off?"이 브라우저에서 켜기":"보호 끄기",R.drawable.ic_route,off,()->{
                d.dismiss();
                change(off,()->{
                    if(a.isFinishing()||a.isDestroyed())return;
                    boolean ok=off?enabled():tunnel==null;
                    Toast.makeText(a,ok?status():"연결 설정을 바꾸지 못했습니다.",Toast.LENGTH_LONG).show();
                    if(ok)a.refreshNetwork();
                });
            }),14);
        });
    }
}
