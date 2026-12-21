package dev.dualos.aegis;

import android.app.Dialog;
import android.content.*;
import android.net.Uri;
import android.view.*;
import android.webkit.*;
import android.widget.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.io.*;

final class BrowserTools {
    private final BrowserActivity a;
    private final WebView web;
    private final BrowserFilter filter;
    private final String url,domain;
    private final Runnable downloads,levels;
    private final BrowserTranslation translation;

    BrowserTools(BrowserActivity activity,WebView web,BrowserFilter filter,String url,Runnable downloads,Runnable levels,BrowserTranslation translation){
        this.translation=translation;
        a=activity;
        this.web=web;
        this.filter=filter;
        this.url=url;
        domain=url==null?"":Uri.parse(url).getHost();
        this.downloads=downloads;
        this.levels=levels;
    }

    private void message(String text){Toast.makeText(a,text,Toast.LENGTH_SHORT).show();}
    private boolean current(){
        if(url==null){message("페이지를 연 뒤 사용할 수 있어요.");return false;}
        if(url.equals(web.getUrl()))return true;
        message("페이지가 바뀌었어요. 도구를 다시 열어 주세요.");
        return false;
    }
    private void tile(LinearLayout row,Dialog dialog,int icon,int color,String text,Runnable run){
        LinearLayout box=a.box(false);
        box.setGravity(Gravity.CENTER);
        a.pad(box,3,14);
        ImageView image=a.icon(icon,color);
        a.pad(image,10,10);
        image.setBackground(a.shape((color&0xffffff)|0x21000000,0,16));
        box.addView(image,a.d(48),a.d(48));
        TextView label=a.label(text,14,a.FG,true);
        label.setGravity(Gravity.CENTER);
        a.add(box,label,8);
        boolean pageRequired=icon!=R.drawable.ic_down&&icon!=R.drawable.ic_route;
        if(pageRequired&&url==null)box.setAlpha(.45f);
        a.touch(box,a.WELL,0,18,()->{
            if(pageRequired&&!current())return;
            dialog.dismiss();run.run();
        });
        if(row.getChildCount()>0)a.gap(row,10);
        a.weight(row,box);
    }

    void show(boolean pending){
        String mode=filter.strong(domain)?"강력":filter.enabled(domain)?"기본":"꺼짐";
        a.sheet("브라우저 도구",url==null?"페이지 연결 전 · 사이트 전용 도구는 잠시 사용할 수 없어요.":domain,(body,d)->{
            LinearLayout first=a.box(true),second=a.box(true),third=a.box(true);
            tile(first,d,R.drawable.ic_gallery,a.ACCENT,"이미지 모아보기",this::gallery);
            tile(first,d,R.drawable.ic_link,a.MINT,"추적 주소 정리",this::clean);
            tile(second,d,R.drawable.ic_filter,a.ACCENT,"광고 차단 · "+mode,levels);
            tile(second,d,R.drawable.ic_cookie,a.AMBER,"쿠키 관리",this::cookies);
            tile(third,d,R.drawable.ic_down,pending?a.AMBER:a.MINT,pending?"보류 파일 확인":"다운로드 보호",downloads);
            tile(third,d,R.drawable.ic_route,a.ACCENT,"이동 보호",()->a.sheet("이동 보호",
                "직접 입력한 주소와 같은 사이트 이동은 허용합니다. 다른 사이트로 자동 이동하면 하단에서 한 번만 허용할 수 있습니다. 강력 모드에서는 직접 누른 외부 링크도 확인합니다. 알려진 광고 주소에는 광고 차단 설정이 우선합니다.",
                (b,dialog)->a.add(b,a.button("사이트별 강도 설정",R.drawable.ic_filter,true,()->{
                    dialog.dismiss();if(current())levels.run();
                }),16)));
            LinearLayout languages=a.box(true);
            tile(languages,d,R.drawable.ic_translate,a.ACCENT,"페이지 번역",()->translation.menu(false));
            tile(languages,d,R.drawable.ic_gallery,a.MINT,"화면 글자 번역",()->translation.menu(true));
            a.add(body,languages,16);a.add(body,first,10);a.add(body,second,10);a.add(body,third,10);
            a.add(body,a.button("HTTPS 연결 보호 · "+BrowserNetwork.label(),R.drawable.ic_route,false,()->{
                d.dismiss();BrowserNetwork.panel(a);
            }),12);
            LinearLayout status=a.box(true);
            status.addView(a.icon(R.drawable.ic_bell,a.MINT),a.d(18),a.d(18));
            a.gap(status,8);
            a.weight(status,a.label("웹 알림 차단 중",13,a.MUTED,false));
            a.add(body,status,18);
        });
    }

    private void gallery(){
        try(var input=a.getResources().openRawResource(R.raw.page_gallery);
            var reader=new BufferedReader(new InputStreamReader(input,java.nio.charset.StandardCharsets.UTF_8))){
            StringBuilder script=new StringBuilder();
            String line;
            while((line=reader.readLine())!=null)script.append(line).append('\n');
            web.evaluateJavascript(script.toString(),result->{
                if("\"shown\"".equals(result))a.galleryOpened(web);
                else if("\"empty\"".equals(result))message("이 페이지에 표시할 HTTPS 이미지가 없어요.");
                else message("이 페이지에서는 미리보기를 열 수 없어요.");
            });
        }catch(IOException e){message("이미지 도구를 불러오지 못했어요.");}
    }

    private void clean(){
        String value=BrowserPolicy.clean(url);
        String detail=url.equals(value)?"제거할 추적 항목이 없거나 보호된 주소입니다.":"추적 항목을 제외했습니다. 현재 페이지는 바뀌지 않습니다.";
        a.sheet("추적 주소 정리",detail+"\n\n"+value,(b,d)->{
            var prefs=a.getSharedPreferences("browser",0);
            Switch auto=new Switch(a);auto.setMinHeight(a.d(48));auto.setText("직접 누른 링크 자동 정리");
            auto.setChecked(prefs.getBoolean("clean",false));
            auto.setOnCheckedChangeListener((v,on)->prefs.edit().putBoolean("clean",on).apply());
            a.add(b,auto,12);
            a.add(b,a.button("주소 복사",R.drawable.ic_link,true,()->{
            d.dismiss();
            if(!current())return;
            a.getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("주소",value));
            message("주소를 복사했어요.");
        }),16);});
    }

    private void cookies(){
        var manager=a.privacy.cookies();
        String root=Uri.parse(url).buildUpon().encodedPath("/").clearQuery().fragment(null).build().toString();
        var names=BrowserPolicy.cookieNames(manager.getCookie(root));
        var visible=BrowserPolicy.cookieNames(manager.getCookie(url));
        var paths=BrowserPolicy.paths(Uri.parse(url).getEncodedPath());
        a.sheet("쿠키 관리",domain+"\n기본 경로 "+names.size()+"개 · 현재 페이지 "+visible.size()+"개 (이름 기준)\n\n삭제하면 로그아웃될 수 있습니다. 상위 도메인과 다른 경로의 쿠키는 남을 수 있습니다.",(b,d)->{
            if(!names.isEmpty())a.add(b,a.deleteButton("이 호스트의 기본 쿠키 삭제",()->{
                d.dismiss();expire(root,names,java.util.Set.of("/"));
            }),18);
            if(!visible.isEmpty()&&paths.size()>1)a.add(b,a.deleteButton("현재 경로와 기본 쿠키 삭제",()->{
                d.dismiss();expire(url,visible,paths);
            }),10);
        });
    }
    private void expire(String address,java.util.Set<String> names,java.util.Set<String> paths){
        if(!current())return;
        var manager=a.privacy.cookies();
        AtomicInteger left=new AtomicInteger(names.size()*paths.size());
        for(String name:names)for(String path:paths){
            manager.setCookie(address,name+"=; Max-Age=0; Path="+path+"; Secure; HttpOnly",ok->{
                if(left.decrementAndGet()!=0||a.isDestroyed()||a.isFinishing())return;
                var remaining=BrowserPolicy.cookieNames(manager.getCookie(address));
                remaining.retainAll(names);
                message("남은 쿠키 이름 "+remaining.size()+"개");
            });
        }
    }
}
