package dev.dualos.aegis;

import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.text.*;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import java.io.IOException;
import java.net.URL;
import java.util.*;
import java.util.stream.Collectors;

final class BrowserStart {
    static final int ICON=143;
    private final MainActivity a;
    private final SavedSites saved;
    private final BrowserShortcuts sites;
    private String editing="",draft="";
    private EditText field;
    private boolean privateField;
    BrowserStart(MainActivity a,Bundle state){
        this.a=a;saved=new SavedSites(a);sites=new BrowserShortcuts(a);
        if(state!=null){
            editing=state.getString("siteIcon","");
            if(!BrowserPrivacy.enabled(a))draft=state.getString("startDraft","");
        }
    }
    void save(Bundle state){
        state.putString("siteIcon",editing);
        if(!privateField&&!BrowserPrivacy.enabled(a))state.putString("startDraft",value());
    }
    private String value(){return field==null?draft:field.getText().toString();}
    void clearDraft(){
        draft="";
        if(field!=null)field.setText("");
    }
    void detach(){
        if(privateField||BrowserPrivacy.enabled(a))clearDraft();else draft=value();
        field=null;
    }
    static URL address(String text)throws IOException{
        String input=text.trim();
        if(!input.isEmpty()&&(!input.contains(":")||input.matches("^[a-zA-Z0-9.-]+:[0-9]+(/.*)?$")))input="https://"+input;
        return SharedLink.fromText(input);
    }
    private void open(String url){
        BrowserActivity browser=BrowserActivity.active(a);
        if(browser!=null&&browser.tabCount()>=6){
            a.info("탭 6개가 열려 있어요","열린 탭 이어보기에서 탭 하나를 닫고 다시 시도하세요.");return;
        }
        if(field!=null)field.setText("");
        draft="";a.openBrowser(url);
    }
    private void send(){
        try{open(address(value()).toString());}catch(IOException e){field.setError(e.getMessage());}
    }
    void draw(LinearLayout body,LinearLayout frame){
        boolean hidden=BrowserPrivacy.enabled(a);
        LinearLayout header=a.box(true);
        header.addView(a.tool(R.drawable.ic_back,"메인으로",()->a.go("home","")),a.d(48),a.d(48));
        a.crest(header,30);a.gap(header,8);a.weight(header,a.label("BlackShield",20,a.FG,true));
        header.addView(a.tool(R.drawable.ic_settings,"바로가기 설정",this::options),a.d(48),a.d(48));
        a.add(body,header,0);
        BrowserActivity browser=BrowserActivity.active(a);
        if(browser!=null){
            LinearLayout active=a.box(true);
            a.weight(active,a.button("열린 탭 이어보기 · "+browser.tabCount()+"개",R.drawable.ic_globe,false,()->a.openBrowser(null)));
            a.gap(active,8);
            active.addView(a.tool(R.drawable.ic_power,"브라우저 전체 종료",()->{browser.closeAll();a.render();}),a.d(48),a.d(48));
            a.add(body,active,14);
        }
        LinearLayout title=a.box(true);
        a.weight(title,a.label("바로가기",22,a.FG,true));
        if(hidden)title.addView(a.pill("비공개",a.MINT));
        a.add(body,title,26);
        List<SavedSites.Site> pinned=saved.list().stream().filter(s->!s.download()).collect(Collectors.toList());
        a.add(body,a.label(pinned.isEmpty()?"자주 찾는 사이트를 추가해 보세요.":"아이콘을 길게 눌러 이름과 이미지를 바꿀 수 있어요.",14,a.MUTED,false),6);
        grid(body,pinned,true);
        List<SavedSites.Site> frequent=sites.frequent(pinned);
        if(!frequent.isEmpty()){
            a.add(body,a.label("자주 방문한 사이트",17,a.FG,true),24);
            grid(body,frequent,false);
        }else if(!hidden&&sites.enabled()){
            a.add(body,a.label("두 번 이상 직접 연 사이트는 도메인만 여기에 표시돼요.",13,a.MUTED,false),22);
        }
        LinearLayout row=a.box(true);row.setBackgroundColor(a.PANEL);a.pad(row,14,12);
        privateField=hidden;
        if(hidden)draft="";
        field=a.linkField("사이트 주소 입력",draft,InputType.TYPE_TEXT_VARIATION_URI);
        field.setSaveEnabled(false);
        field.setContentDescription("브라우저 URL");
        field.setImeOptions(EditorInfo.IME_ACTION_GO|EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        field.setOnEditorActionListener((v,action,event)->{
            if(action!=EditorInfo.IME_ACTION_GO&&(event==null||event.getKeyCode()!=KeyEvent.KEYCODE_ENTER||event.getAction()!=KeyEvent.ACTION_DOWN))return false;
            send();return true;
        });
        a.weight(row,field);a.gap(row,9);
        ImageView send=a.icon(R.drawable.ic_send,a.light?0xff304052:0xffeff3f8);
        a.pad(send,14,14);send.setContentDescription("사이트 열기");
        a.touch(send,a.light?0xffdbe1e8:0xff424c59,a.light?0xffaebac7:0xff748191,18,this::send);
        row.addView(send,a.d(50),a.d(50));a.add(frame,row,0);
    }
    private void grid(LinearLayout body,List<SavedSites.Site> entries,boolean pinned){
        int columns=Math.max(2,Math.min(8,(a.getResources().getConfiguration().screenWidthDp-40)/90));
        int size=entries.size()+(pinned?1:0);
        for(int start=0;start<size;start+=columns){
            LinearLayout row=a.box(true);
            for(int i=start;i<start+columns;i++){
                if(i>=size){a.weight(row,new Space(a));continue;}
                var site=i<entries.size()?entries.get(i):null;
                a.weight(row,tile(site,pinned));
            }
            a.add(body,row,12);
        }
    }
    private View tile(SavedSites.Site site,boolean pinned){
        LinearLayout tile=a.box(false);tile.setGravity(Gravity.CENTER_HORIZONTAL);a.pad(tile,2,6);
        String title=site==null?"추가":site.title();
        String url=site==null?"":site.address().toString();
        ImageView icon=a.icon(site==null?R.drawable.ic_plus:R.drawable.ic_globe,0);
        if(site==null){
            icon.setBackground(a.shape(a.WELL,a.LINE,20));icon.setColorFilter(a.ACCENT);a.pad(icon,17,17);
        }else{
            int[] colors={0xff3971cf,0xff0f827d,0xff7752bb,0xffac596d,0xff336984,0xff4464a6};
            int color=colors[Math.floorMod(site.address().getHost().hashCode(),colors.length)];
            GradientDrawable bg=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{Color.rgb(
                Color.red(color)+38,Color.green(color)+38,Color.blue(color)+38),color});
            bg.setCornerRadius(a.d(20));icon.setBackground(bg);icon.setColorFilter(Color.WHITE);a.pad(icon,14,14);
            sites.loadIcon(url,image->{
                if(image==null||a.isDestroyed())return;
                icon.clearColorFilter();a.pad(icon,0,0);
                icon.setBackground(a.shape(a.WELL,0,20));icon.setClipToOutline(true);
                icon.setImageBitmap(image);icon.setScaleType(ImageView.ScaleType.CENTER_CROP);
            });
        }
        tile.addView(icon,a.d(62),a.d(62));
        TextView label=a.label(title,13,a.FG,true);label.setGravity(Gravity.CENTER);
        label.setSingleLine();label.setEllipsize(TextUtils.TruncateAt.END);a.add(tile,label,8);
        a.touch(tile,Color.TRANSPARENT,0,16,()->{if(site==null)addShortcut(value());else open(url);});
        tile.setContentDescription(site==null?"바로가기 추가":title+" 열기");
        if(site!=null)tile.setOnLongClickListener(v->{
            if(pinned)a.siteEditor(saved,site);
            else a.sheet("자주 방문한 사이트",url,(b,d)->{
                a.add(b,a.button("바로가기에 추가",R.drawable.ic_plus,true,()->{d.dismiss();addShortcut(url);}),10);
                a.add(b,a.deleteButton("방문 기록에서 삭제",()->{sites.forget(site.address());d.dismiss();a.render();}),8);
            });
            return true;
        });
        return tile;
    }
    private void addShortcut(String initial){
        a.sheet("바로가기 추가","저장한 사이트에도 함께 추가됩니다.",(b,d)->{
            EditText url=a.linkField("사이트 주소",initial,InputType.TYPE_TEXT_VARIATION_URI);
            EditText alias=a.linkField("이름 (선택)","",InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
            alias.setFilters(new InputFilter[]{new InputFilter.LengthFilter(80)});
            a.add(b,url,12);a.add(b,alias,8);
            a.add(b,a.button("추가",R.drawable.ic_plus,true,()->{
                try{
                    URL target=address(url.getText().toString());
                    if(!saved.add(target)){url.setError("이미 저장한 주소예요.");return;}
                    saved.rename(target,alias.getText().toString());
                    if(field!=null)field.setText("");
                    d.dismiss();a.render();
                }catch(IOException e){url.setError(e.getMessage());}
            }),12);
        });
    }
    private void options(){
        a.sheet("바로가기 설정","비공개 모드에서는 자동 기록과 표시를 중단합니다. 직접 저장한 사이트는 유지됩니다.",(b,d)->{
            Switch on=new Switch(a);on.setText("자주 방문한 사이트 표시");on.setTextColor(a.FG);
            on.setChecked(sites.enabled());on.setMinHeight(a.d(52));
            on.setOnCheckedChangeListener((v,checked)->{sites.enabled(checked);d.dismiss();a.render();});
            a.add(b,on,10);
            a.add(b,a.label("표시를 끄면 자동 기록도 지워집니다.",13,a.MUTED,false),4);
            a.add(b,a.deleteButton("자동 기록 지우기",()->{sites.clear();d.dismiss();a.render();}),12);
        });
    }
    void editIcon(LinearLayout b,android.app.Dialog dialog,SavedSites.Site site){
        String url=site.address().toString();
        a.add(b,a.button("아이콘 이미지 선택",R.drawable.ic_gallery,false,()->{
            editing=url;
            try{
                a.startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"),ICON);
                dialog.dismiss();
            }catch(ActivityNotFoundException e){editing="";a.info("이미지 선택 불가","파일 선택 앱이 필요해요.");}
        }),8);
        sites.loadIcon(url,image->{
            if(image==null||!dialog.isShowing()||a.isDestroyed())return;
            a.add(b,a.button("기본 아이콘으로 복원",R.drawable.ic_globe,false,()->{
                sites.reset(url);dialog.dismiss();a.render();
            }),8);
        });
    }
    void picked(Uri uri){
        String target=editing;editing="";
        if(uri==null||target.isEmpty())return;
        a.task("아이콘 만드는 중",false,()->{
            if(saved.list().stream().noneMatch(s->!s.download()&&s.address().toString().equals(target)))return "바로가기가 삭제됐어요.";
            try{sites.setIcon(target,uri);return "바로가기 아이콘을 변경했어요.";}
            catch(IOException|RuntimeException e){return "이미지를 읽지 못했어요. 다른 사진을 선택하세요.";}
        });
    }
}
