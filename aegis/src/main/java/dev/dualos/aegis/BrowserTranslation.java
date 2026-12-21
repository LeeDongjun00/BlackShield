package dev.dualos.aegis;

import android.app.Dialog;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.net.Uri;
import android.view.*;
import android.webkit.WebView;
import android.widget.*;
import com.google.mlkit.nl.translate.*;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.*;
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.BooleanSupplier;
import org.json.*;

final class BrowserTranslation {
    private final BrowserActivity a;
    private final WebView web;
    private final BooleanSupplier active;
    private final Map<String,String> automatic;
    private final TextView bar;
    private final Runnable poll=this::next;
    private Translator translator;
    private Dialog panel;
    private String key,page;
    private boolean busy;
    private int generation,count;

    BrowserTranslation(BrowserActivity a,WebView web,LinearLayout frame,BooleanSupplier active,Map<String,String> automatic){
        this.a=a;this.web=web;this.active=active;this.automatic=automatic;
        bar=a.label("",14,a.ACCENT,true);bar.setGravity(Gravity.CENTER);
        bar.setBackgroundColor(a.WELL);bar.setMinHeight(a.d(44));bar.setVisibility(View.GONE);
        frame.addView(bar,-1,-2);
    }
    private void status(String text,Runnable action){
        bar.setText(text);bar.setOnClickListener(v->action.run());bar.setVisibility(View.VISIBLE);
    }
    private String name(String lang){return "ja".equals(lang)?"일본어":"영어";}
    private boolean valid(int id){
        return id==generation&&page!=null&&page.equals(web.getUrl())&&!a.isDestroyed()&&!a.isFinishing();
    }
    void reset(){
        generation++;web.removeCallbacks(poll);
        if(panel!=null)panel.dismiss();
        if(translator!=null)translator.close();
        panel=null;translator=null;key=null;page=null;busy=false;count=0;
        bar.setVisibility(View.GONE);
    }
    private void restore(){
        if(key!=null)web.evaluateJavascript("window."+key+"?.stop()",null);
        reset();
    }
    void loaded(String url){
        if(url.equals(page))return;
        restore();page=url;
        int id=generation;
        String lang=automatic.get(Uri.parse(url).getHost());
        if(lang!=null){start(lang,false);return;}
        web.evaluateJavascript("(()=>{\n  const lang=document.documentElement.lang.toLowerCase().split('-')[0];\n  if(lang)return lang==='ja'||lang==='en'?lang:'';\n  const s=(document.body?.innerText||'').slice(0,900);\n  if(/[가-힣]{2}/.test(s))return '';\n  if(/[ぁ-ヿ]/.test(s))return 'ja';\n  return (s.match(/[a-zA-Z]{3,}/g)||[]).length>=8?'en':'';\n})()\n",value->{
            if(valid(id)&&translator==null&&("\"ja\"".equals(value)||"\"en\"".equals(value)))
                status(name(value.substring(1,3))+" 페이지  ·  한국어로 번역하기",()->menu(false));
        });
    }
    void menu(boolean screen){
        String url=web.getUrl();
        if(!BrowserActivity.allowed(url))return;
        String site=Uri.parse(url).getHost();
        String detail=screen?"현재 보이는 이미지와 본문을 함께 읽어요. 민감한 정보가 보이면 먼저 가려 주세요. 결과는 별도 창에 표시됩니다."
            :"본문을 한국어로 바꿔요. 위쪽 번역 표시를 누르면 원문으로 돌아갑니다.";
        panel=a.sheet(screen?"화면 글자 번역":"페이지 번역",detail+"\n\nGoogle 번역 · 기기에서 처리하며 처음에는 언어 모델을 다운로드합니다. 데이터 요금이 발생할 수 있어요.",(b,d)->{
            Switch auto=new Switch(a);
            if(!screen){
                auto.setText(site+" 자동 번역 · 브라우저 종료까지");auto.setTextColor(a.FG);auto.setMinHeight(a.d(48));
                auto.setChecked(automatic.containsKey(site));
                auto.setOnCheckedChangeListener((v,on)->{if(!on)automatic.remove(site);});a.add(b,auto,12);
            }
            for(String lang:List.of("ja","en"))a.add(b,a.button(name(lang)+" → 한국어",R.drawable.ic_translate,true,()->{
                d.dismiss();
                if(!url.equals(web.getUrl())||!active.getAsBoolean())return;
                if(auto.isChecked())automatic.put(site,lang);
                start(lang,screen);
            }),10);
            if(key!=null)a.add(b,a.button("원문 보기",R.drawable.ic_back,false,()->{d.dismiss();restore();}),10);
            if(!screen)a.add(b,a.button("이번 페이지 안내 닫기",R.drawable.ic_close,false,()->{d.dismiss();restore();}),10);
        });
    }
    private void fail(int id,String message){
        if(valid(id)){restore();status(message+" · 닫기",this::reset);}
    }
    private void start(String lang,boolean screen){
        restore();page=web.getUrl();int id=generation;
        translator=Translation.getClient(new TranslatorOptions.Builder().setSourceLanguage(lang).setTargetLanguage("ko").build());
        status(name(lang)+" 번역 모델 준비 중  ·  취소",this::restore);
        translator.downloadModelIfNeeded().addOnSuccessListener(ignore->{
            if(!valid(id))return;
            if(screen){
                status("화면 글자 읽는 중  ·  취소",this::restore);
                web.post(()->capture(id,lang));return;
            }
            key="bs"+UUID.randomUUID().toString().replace("-","");
            status("Google 번역 중  ·  원문 보기",this::restore);
            try(var in=a.getResources().openRawResource(R.raw.page_translate)){
                BufferedReader reader=new BufferedReader(new InputStreamReader(in,StandardCharsets.UTF_8));
                StringBuilder script=new StringBuilder();
                for(String line;(line=reader.readLine())!=null;)script.append(line).append('\n');
                web.evaluateJavascript(script+"('"+key+"','"+lang+"')",result->{
                    if(!valid(id))return;
                    if("true".equals(result))next();else fail(id,"본문을 열 수 없어요");
                });
            }catch(IOException e){fail(id,"번역 도구를 열 수 없어요");}
        }).addOnFailureListener(e->fail(id,"모델 준비 실패 · 네트워크와 저장 공간 확인"));
    }
    void resume(){
        if(key!=null&&!busy){web.removeCallbacks(poll);next();}
    }
    private void next(){
        int id=generation;
        if(!valid(id)||!active.getAsBoolean()||busy||key==null)return;
        busy=true;
        web.evaluateJavascript("window."+key+"?.next()",raw->{
            if(!valid(id))return;
            try{
                if(raw==null||raw.length()>300000)throw new JSONException("batch");
                JSONArray batch=new JSONArray(raw);
                if(batch.length()>12)throw new JSONException("size");
                if(batch.length()==0){
                    busy=false;status(count==0?"번역할 글자 없음  ·  닫기":"Google 번역  ·  원문 보기",this::restore);
                    web.postDelayed(poll,1500);
                }else translate(id,batch,new JSONArray());
            }catch(JSONException e){fail(id,"본문을 읽을 수 없어요");}
        });
    }
    private void translate(int id,JSONArray batch,JSONArray out){
        if(!valid(id))return;
        if(out.length()==batch.length()){
            web.evaluateJavascript("window."+key+"?.apply("+out+")",ignore->{
                if(!valid(id))return;
                busy=false;count+=out.length();status("Google 번역  ·  원문 보기",this::restore);
                web.postDelayed(poll,80);
            });return;
        }
        JSONArray pair=batch.optJSONArray(out.length());
        if(pair==null||pair.optString(1).length()>4000){fail(id,"본문 형식 오류");return;}
        translator.translate(pair.optString(1)).addOnSuccessListener(text->{
            if(!valid(id))return;
            out.put(new JSONArray().put(pair.optInt(0)).put(text));translate(id,batch,out);
        }).addOnFailureListener(e->fail(id,"번역을 완료하지 못했어요"));
    }
    private void capture(int id,String lang){
        if(!valid(id))return;
        int w=web.getWidth(),h=web.getHeight();
        if(!active.getAsBoolean()||w<1||h<1){reset();return;}
        float scale=Math.min(1f,2048f/Math.max(w,h));
        Bitmap bitmap=Bitmap.createBitmap(Math.max(1,(int)(w*scale)),Math.max(1,(int)(h*scale)),Bitmap.Config.ARGB_8888);
        Canvas canvas=new Canvas(bitmap);canvas.scale(scale,scale);canvas.translate(-web.getScrollX(),-web.getScrollY());
        web.draw(canvas);
        TextRecognizer reader="ja".equals(lang)?TextRecognition.getClient(new JapaneseTextRecognizerOptions.Builder().build())
            :TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
        reader.process(InputImage.fromBitmap(bitmap,0)).addOnCompleteListener(task->{
            reader.close();bitmap.recycle();
            if(!valid(id))return;
            if(!task.isSuccessful()){fail(id,"글자를 읽지 못했어요");return;}
            String text=task.getResult().getText().trim();
            if(text.isEmpty()){fail(id,"글자를 찾지 못했어요");return;}
            if(text.length()>5000){fail(id,"화면을 확대하고 다시 시도하세요");return;}
            status("화면 글자 번역 중  ·  취소",this::restore);
            translator.translate(text).addOnSuccessListener(result->{
                if(!valid(id))return;
                reset();
                if(active.getAsBoolean())panel=a.sheet("화면 글자 번역","Google 번역 · "+name(lang)+" → 한국어\n\n"+result+"\n\n인식한 원문\n"+text,(b,d)->{});
            }).addOnFailureListener(e->fail(id,"화면 번역 실패"));
        });
    }
}
