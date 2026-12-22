package dev.dualos.aegis;

import android.content.*;
import android.webkit.*;
import android.widget.*;
import androidx.webkit.*;
import java.util.UUID;

final class BrowserPrivacy {
    private static final String PREFIX="bs_private_";
    private static boolean swept;
    private static String pending;
    private static String token;
    private static boolean clearing;

    static boolean supported(){
        return WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)
            &&WebViewFeature.isFeatureSupported(WebViewFeature.DELETE_BROWSING_DATA);
    }
    static boolean enabled(Context c){
        return c.getSharedPreferences("browser",0).getBoolean("private",false);
    }
    static void put(Intent intent,String url){
        token=UUID.randomUUID().toString();pending=url;
        intent.putExtra("privateToken",token);
    }
    static String take(Intent intent){
        if(!intent.hasExtra("privateToken"))return intent.getStringExtra("url");
        if(token==null||!token.equals(intent.getStringExtra("privateToken")))return null;
        String value=pending;token=null;pending=null;return value;
    }
    static void sweep(){
        if(swept||!supported())return;
        swept=true;
        var store=ProfileStore.getInstance();
        for(String name:store.getAllProfileNames())if(name.startsWith(PREFIX)){
            try{store.deleteProfile(name);}catch(IllegalStateException ignored){}
        }
    }
    private final String name;
    private Profile profile;
    private boolean closed;
    BrowserPrivacy(boolean privateMode){
        name=privateMode?PREFIX+UUID.randomUUID():null;
    }
    boolean hidden(){return name!=null;}
    static boolean clearing(){return clearing;}
    void configure(WebView web){
        if(hidden()){
            WebViewCompat.setProfile(web,name);
            profile=WebViewCompat.getProfile(web);
            web.getSettings().setCacheMode(WebSettings.LOAD_NO_CACHE);
            web.setImportantForAutofill(android.view.View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        }
        cookies().setAcceptThirdPartyCookies(web,false);
    }
    CookieManager cookies(){return profile==null?CookieManager.getInstance():profile.getCookieManager();}
    void finish(Context c){
        if(closed)return;
        closed=true;
        if(hidden()){
            if(profile!=null)WebStorageCompat.deleteBrowsingData(profile.getWebStorage(),()->{});
        }else if(c.getSharedPreferences("browser",0).getBoolean("wipe",false)&&
                WebViewFeature.isFeatureSupported(WebViewFeature.DELETE_BROWSING_DATA)){
            clearing=true;
            WebStorageCompat.deleteBrowsingData(WebStorage.getInstance(),()->clearing=false);
        }
    }
    static void settings(MainActivity a,LinearLayout body){
        var prefs=a.getSharedPreferences("browser",0);
        boolean active=BrowserActivity.active(a)!=null;
        a.add(body,a.label("개인정보 보호",14,a.MUTED,true),22);
        var panel=a.panel();
        a.pad(panel,18,8);
        boolean support=supported();
        toggle(a,panel,"비공개 브라우징","private",!active&&(support||enabled(a)));
        a.add(panel,a.label(active?"모드를 바꾸려면 브라우저를 전체 종료하세요.":support?
            "기록을 복원하지 않고 별도 쿠키를 사용합니다. 직접 저장한 사이트와 격리 파일은 남습니다.":"비공개 모드 사용에는 WebView 업데이트가 필요합니다.",13,a.MUTED,false),2);
        toggle(a,panel,"일반 모드 종료 시 쿠키·캐시 삭제","wipe",
            WebViewFeature.isFeatureSupported(WebViewFeature.DELETE_BROWSING_DATA));
        a.add(panel,a.label("전체 종료 시 일반 사이트 저장소까지 지워져 로그아웃됩니다.",13,a.MUTED,false),2);
        Switch secure=toggle(a,panel,"최근 앱 화면 및 캡처 보호","secure",true);
        secure.setOnCheckedChangeListener((v,on)->{
            prefs.edit().putBoolean("secure",on).apply();a.protect();
            var browser=BrowserActivity.active(a);if(browser!=null)browser.protect();
        });
        a.add(panel,a.label("앱 잠금은 생체인증 또는 기기 PIN·패턴·암호로 해제합니다.",13,a.MUTED,false),10);
        boolean lock=prefs.getBoolean("lock",false);
        a.add(panel,a.button(lock?"앱 잠금 해제 설정":"생체인증·기기 잠금 사용",R.drawable.ic_filter,false,()->{
            a.guard.authenticate(()->{
                prefs.edit().putBoolean("lock",!lock).apply();
                a.protect();a.render();
            });
        }),10);
        a.add(body,panel,8);
    }
    private static Switch toggle(MainActivity a,LinearLayout body,String title,String key,boolean enabled){
        var prefs=a.getSharedPreferences("browser",0);
        Switch option=new Switch(a);
        option.setText(title);option.setTextColor(a.FG);option.setMinHeight(a.d(50));
        option.setEnabled(enabled);option.setChecked(prefs.getBoolean(key,false));
        option.setOnCheckedChangeListener((v,on)->{if("private".equals(key))a.clearStartDraft();prefs.edit().putBoolean(key,on).apply();a.protect();});
        a.add(body,option,2);
        return option;
    }
}
