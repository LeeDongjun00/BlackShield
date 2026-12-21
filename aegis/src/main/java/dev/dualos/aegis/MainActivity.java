package dev.dualos.aegis;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.*;
import android.provider.OpenableColumns;
import android.database.Cursor;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.io.*;
import java.util.*;

public final class MainActivity extends Surface implements Vault.Listener {
    private Vault vault;
    private BrowserStart startPage;
    private LinearLayout frame,body;
    private String tab="home",selected="",filter="전체",exportId="";
    private String linkDraft="";
    private EditText linkInput;
    private int exportIndex=-2;
    private String outgoing="";
    private void sendReadyBook(){
        if(vault.listener!=this||guard.blocked()||!vault.phase.isEmpty()||vault.readyBook==null)return;
        BookTransfer book=vault.readyBook;
        vault.readyBook=null;
        try{
            outgoing=book.file.getName();
            startActivityForResult(book.intent(this),141);
        }catch(RuntimeException error){
            outgoing="";book.file.delete();vault.message="만화카페 링크를 열 수 없어요. 설치 상태를 확인하세요.";
        }
    }
    @Override void onUnlocked(){sendReadyBook();}
    private int inboxOffset;
    private String search="";
    private boolean largest;
    private boolean follow;
    private ScrollView scroll;
    private TextView transferLabel,selectionLabel;
    private ProgressBar progressBar;
    private final Set<Integer> picked=new LinkedHashSet<>();
    private String selectionId="";
    private void selectionCount(){
        if(selectionLabel==null)return;
        selectionLabel.setText(picked.isEmpty()?"저장할 이미지를 선택하세요":"선택한 "+picked.size()+"장 PNG 저장");
        selectionLabel.setEnabled(!picked.isEmpty());
        selectionLabel.setAlpha(picked.isEmpty()?.55f:1f);
    }
    private void updateBar(){
        if(progressBar==null)return;
        int total=vault.pngTotal;
        progressBar.setIndeterminate(total==0);
        if(total>0){progressBar.setMax(total);progressBar.setProgress(vault.pngDone);}
    }
    @Override public void transferChanged(String text){
        if(transferLabel!=null)transferLabel.setText(text);updateBar();
    }
    private Dialog downloadPrompt;
    private Vault.DownloadApproval shownDownload;
    private final androidx.activity.OnBackPressedCallback navigateBack=new androidx.activity.OnBackPressedCallback(false) {
        @Override public void handleOnBackPressed(){go(!selected.isEmpty()?"vault":tab.equals("lab")?"settings":"home","");}
    };

    @Override public void onCreate(Bundle state){
        super.onCreate(state);startPage=new BrowserStart(this,state);BrowserPrivacy.sweep();vault=Vault.get(this);getOnBackPressedDispatcher().addCallback(this,navigateBack);
        if(state!=null){
            tab=state.getString("tab","home");selected=state.getString("sel","");filter=state.getString("filter","전체");
            exportId=state.getString("export","");exportIndex=state.getInt("member",-2);follow=state.getBoolean("follow");
            outgoing=state.getString("outgoing","");
            selectionId=state.getString("selectionId","");
            int[] selectedPages=state.getIntArray("picked");
            if(selectedPages!=null)for(int i:selectedPages)picked.add(i);
            resultPage=state.getInt("resultPage");resultFilter=state.getInt("resultFilter");
            linkDraft=state.getString("linkDraft","");
            search=state.getString("search","");largest=state.getBoolean("largest");inboxOffset=state.getInt("offset");
        }
        if(state==null){
            Intent i=getIntent();String raw=Intent.ACTION_SEND.equals(i.getAction())?i.getStringExtra(Intent.EXTRA_TEXT):
                Intent.ACTION_VIEW.equals(i.getAction())?i.getDataString():null;
            if(raw!=null){
                try{linkDraft=SharedLink.fromText(raw).toString();}catch(IOException e){linkDraft=raw.trim();}
            }
        }
        render();
    }
    @Override protected void onResume(){
        super.onResume();vault.listener=this;
        BrowserActivity browser=BrowserActivity.active(this);
        if(browser!=null&&browser.returning()){
            Intent result=browser.takeDownload();
            tab="home";selected="";scroll=null;
            if(result!=null)download(result.getStringExtra("url"),result.getStringExtra("page"),result.getStringExtra("agent"),
                result.getBooleanExtra("game",false),result.getStringExtra("expectedName"));
        }
        if(follow&&vault.phase.isEmpty()&&vault.lastId.isEmpty())render();else changed();
    }
    @Override protected void onPause(){if(vault.listener==this)vault.listener=null;super.onPause();}
    @Override protected void onSaveInstanceState(Bundle b){
        super.onSaveInstanceState(b);startPage.save(b);b.putString("tab",tab);b.putString("sel",selected);b.putString("filter",filter);
        b.putString("export",exportId);b.putInt("member",exportIndex);b.putBoolean("follow",follow);
        if(!BrowserPrivacy.enabled(this))b.putString("linkDraft",linkInput==null?linkDraft:linkInput.getText().toString());
        b.putString("outgoing",outgoing);
        b.putString("selectionId",selectionId);b.putIntArray("picked",picked.stream().mapToInt(Integer::intValue).toArray());
        b.putInt("resultPage",resultPage);b.putInt("resultFilter",resultFilter);
        b.putString("search",search);b.putBoolean("largest",largest);b.putInt("offset",inboxOffset);
    }
    @Override public void changed(){
        if(isFinishing()||isDestroyed())return;
        sendReadyBook();
        if(follow && vault.phase.isEmpty()){if(!vault.lastId.isEmpty()){selected=vault.lastId;tab="vault";}follow=false;}
        render();
        if(vault.pendingDownload==null){
            if(downloadPrompt!=null)downloadPrompt.dismiss();
            shownDownload=null;
        }else if(shownDownload!=vault.pendingDownload){
            shownDownload=vault.pendingDownload;
            Vault.DownloadApproval request=shownDownload;
            String detail=request.name+"\n"+request.host+"\n"+(request.length>=0?bytes(request.length):"크기 미상")+
                (request.type==null?"":"\n"+request.type);
            downloadPrompt=sheet("최종 수신 파일 확인",detail,(b,dialog)->add(b,button("격리함에 받기",R.drawable.ic_down,true,()->{
                request.decide(true);dialog.dismiss();
            }),16));
            downloadPrompt.setOnDismissListener(d->request.decide(false));
        }
    }
    @Override protected void onDestroy(){
        if(downloadPrompt!=null)downloadPrompt.dismiss();
        super.onDestroy();
    }
    void task(String title,boolean open,Vault.Task task){
        if(!vault.phase.isEmpty()){info("작업 진행 중",vault.phase);return;}
        if(open){vault.lastId="";follow=true;}vault.start(title,task);
    }
    void render(){
        startPage.detach();
        if(linkInput!=null){linkDraft=linkInput.getText().toString();linkInput=null;}
        navigateBack.setEnabled(!selected.isEmpty()||!tab.equals("home"));
        int oldY=scroll==null?0:scroll.getScrollY();
        frame=box(false);frame.setBackgroundColor(BG);frame.setOnApplyWindowInsetsListener((v,in)->{
            android.graphics.Insets a=in.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());
            v.setPadding(a.left,a.top,a.right,a.bottom);return in;});
        setContentView(frame);scroll=new ScrollView(this);scroll.setFillViewport(true);
        body=box(false);pad(body,20,20);scroll.setVerticalScrollBarEnabled(false);scroll.addView(body);frame.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        transferLabel=null;progressBar=null;selectionLabel=null;
        if(!selectionId.equals(selected)){selectionId="";picked.clear();}
        if(!vault.phase.isEmpty()){LinearLayout busy=panel();
            transferLabel=label(vault.transferText.isEmpty()?vault.phase:vault.transferText,16,MINT,true);
            add(busy,transferLabel,0);
            progressBar=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);updateBar();add(busy,progressBar,8);add(body,busy,0);}
        if(!vault.message.isEmpty()){
            LinearLayout banner=box(true);pad(banner,14,4);banner.setBackground(shape(WELL,0,16));weight(banner,label(vault.message,15,FG,false));
            banner.addView(tool(R.drawable.ic_close,"메시지 닫기",()->{vault.message="";render();}),d(48),d(48));add(body,banner,6);
        }
        if(!selected.isEmpty()){try{detail(vault.load(selected));}catch(Exception e){selected="";tab="vault";inbox();}}
        else switch(tab){
            case "browser" -> startPage.draw(body,frame);
            case "lab" -> lab();
            case "settings" -> settings();
            case "vault" -> inbox();
            case "sites","downloads" -> {
                SavedSites saved=new SavedSites(this);
                savedLinks(saved,saved.list(),tab.equals("downloads"));
            }
            default -> home();
        }
        if(tab.equals("browser")&&selected.isEmpty())return;
        boolean inSettings=tab.equals("settings")||tab.equals("lab");
        if(!inSettings&&selected.isEmpty())addLinkComposer();
        LinearLayout nav=box(true);nav.setBackgroundColor(PANEL);pad(nav,20,8);navButton(nav,"홈","home",R.drawable.ic_apps);
        gap(nav,10);
        ImageView gear=tool(R.drawable.ic_settings,"설정",()->go("settings",""));
        gear.setSelected(inSettings);gear.setColorFilter(inSettings?ACCENT:MUTED);
        if(inSettings)gear.setBackground(shape(WELL,0,24));
        nav.addView(gear,d(48),d(48));frame.addView(nav,-1,-2);
        ScrollView target=scroll;target.post(()->target.scrollTo(0,oldY));
    }
    void navButton(LinearLayout nav,String title,String key,int icon){
        boolean active=tab.equals(key);int color=active?ACCENT:MUTED;
        LinearLayout b=box(true);b.setMinimumHeight(d(48));b.setGravity(Gravity.CENTER);
        b.addView(icon(icon,color),d(19),d(19));gap(b,8);b.addView(label(title,14,color,active));
        touch(b,active?WELL:PANEL,0,24,()->go(key,""));b.setSelected(active);weight(nav,b);
    }
    void go(String key,String id){tab=key;selected=id;resultPage=resultFilter=0;scroll=null;render();}
    void home(){
        LinearLayout header=box(true);
        crest(header,46);gap(header,12);weight(header,label(getString(R.string.app_name),26,FG,true));
        add(body,header,0);
        List<SavedSites.Site> links=new SavedSites(this).list();
        long downloads=links.stream().filter(SavedSites.Site::download).count();
        LinearLayout first=box(true),second=box(true);
        homeCard(first,"격리함",vault.count()+"개",R.drawable.ic_tray,ACCENT,()->go("vault",""));
        homeCard(first,"저장한 사이트",(links.size()-downloads)+"개",R.drawable.ic_bookmark,MINT,()->go("sites",""));
        homeCard(second,"다운로드 링크",downloads+"개",R.drawable.ic_down,AMBER,()->go("downloads",""));
        homeCard(second,"브라우저","바로가기",R.drawable.ic_globe,light?0xff6745aa:0xffc9b8ff,()->go("browser",""));
        add(body,first,22);add(body,second,12);
        add(body,button("기존 파일 검사",R.drawable.ic_file,false,this::pick),18);
        transfers();
    }
    void homeCard(LinearLayout row,String title,String detail,int icon,int tint,Runnable action){
        LinearLayout card=box(false);pad(card,14,15);card.setMinimumHeight(d(132));
        LinearLayout top=box(true);
        ImageView badge=icon(icon,tint);
        badge.setBackground(shape((tint&0xffffff)|0x20000000,0,14));pad(badge,10,10);
        top.addView(badge,d(42),d(42));
        top.addView(new android.widget.Space(this),new LinearLayout.LayoutParams(0,1,1));
        top.addView(icon(R.drawable.ic_chevron,MUTED),d(17),d(17));
        add(card,top,0);
        add(card,label(title,16,FG,true),14);
        BrowserActivity browser=BrowserActivity.active(this);
        if(icon==R.drawable.ic_globe&&browser!=null){
            LinearLayout actions=box(true);
            TextView address=label("탭 "+browser.tabCount()+"개",14,tint,false);address.setMinimumHeight(d(44));
            weight(actions,address);
            actions.addView(tool(R.drawable.ic_power,"브라우저 전체 종료",()->{
                browser.closeAll();render();
            }),d(44),d(44));
            add(card,actions,0);
            card.setContentDescription("브라우저 시작 화면 · 탭 "+browser.tabCount()+"개");
        }else{
            TextView subtitle=label(detail,14,tint,false);
            if(browser!=null&&icon==R.drawable.ic_down)subtitle.setMinimumHeight(d(44));
            add(card,subtitle,browser!=null&&icon==R.drawable.ic_down?0:5);
        }
        touch(card,PANEL,LINE,20,action);
        LinearLayout.LayoutParams layout=new LinearLayout.LayoutParams(0,ViewGroup.LayoutParams.WRAP_CONTENT,1);
        if(row.getChildCount()>0)layout.setMarginStart(d(12));
        row.addView(card,layout);
    }
    void transfers(){
        if(vault.activeConnection!=null)add(body,button("수신 중단",0,false,vault::pauseDownload),8);
        if(!vault.phase.isEmpty())return;
        for(JSONObject pending:vault.pendingTransfers())resumeTransfer(pending);
    }
    void inbox(){
        int countFiles=vault.count();
        LinearLayout hero=featurePanel(),row=box(true),count=box(false),number=box(true);
        add(count,label(getString(R.string.stored_count),15,MUTED,true),0);
        number.setBaselineAligned(true);number.setGravity(Gravity.BOTTOM);
        number.addView(label(Integer.toString(countFiles),44,FG,true));gap(number,5);
        number.addView(label(getString(R.string.count_unit),18,MUTED,false));add(count,number,6);weight(row,count);
        crest(row,82);add(hero,row,0);
        add(hero,button("기존 파일 검사",R.drawable.ic_file,false,this::pick),18);
        add(body,hero,4);
        transfers();
        LinearLayout h=box(true);weight(h,label("격리함",21,FG,true));
        if(!filter.equals("전체"))h.addView(pill(filter,ACCENT));
        h.addView(tool(R.drawable.ic_filter,"필터 · "+filter,this::filters),d(48),d(48));
        h.addView(new View(this),d(6),1);h.addView(tool(R.drawable.ic_info,"격리함 안내",this::vaultInfo),d(48),d(48));add(body,h,24);
        LinearLayout options=box(true);
        EditText input=linkField("파일명 검색",search,InputType.TYPE_TEXT_VARIATION_NORMAL);
        weight(options,input);gap(options,6);
        Runnable submit=()->{search=input.getText().toString().trim();inboxOffset=0;go("vault","");};
        input.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        input.setOnEditorActionListener((v,action,event)->{if(action!=3)return false;submit.run();return true;});
        options.addView(button("검색",0,false,submit));gap(options,6);
        options.addView(button(largest?"큰 순":"최신순",0,false,()->{largest=!largest;submit.run();}));
        add(body,options,8);
        if(countFiles==0){add(body,label("아직 받은 파일이 없습니다",15,MUTED,false),18);return;}
        LinearLayout target=body;
        TextView loading=label("목록 불러오는 중",14,MUTED,false);add(body,loading,14);
        String query=search,state=filter;boolean sort=largest;int offset=inboxOffset;
        java.util.concurrent.CompletableFuture.supplyAsync(()->{
            try{return vault.index.page(query,state,sort,offset);}
            catch(Exception e){throw new java.util.concurrent.CompletionException(e);}
        }).whenComplete((page,error)->runOnUiThread(()->{
            if(body!=target||isDestroyed()||isFinishing())return;
            if(error!=null){loading.setText("목록을 불러오지 못했습니다.");return;}
            inboxOffset=page.offset();
            loading.setText(page.total()==0?"일치하는 항목이 없습니다":page.total()+"개 중 "+(inboxOffset+1)+"–"+(inboxOffset+page.rows().size()));
            LinearLayout group=box(false);group.setBackground(shape(PANEL,0,18));group.setClipToOutline(true);
            for(var r:page.rows()){
                LinearLayout card=panel();resultRow(card,r.name(),bytes(r.size()),r.status());
                touch(card,PANEL,0,0,()->go("vault",r.id()));
                if(group.getChildCount()>0)divider(group);add(group,card,0);
            }
            add(body,group,8);
            if(page.total()>VaultIndex.LIMIT){
                LinearLayout pager=box(true);
                if(inboxOffset>0)weight(pager,button("이전",0,false,()->{inboxOffset-=VaultIndex.LIMIT;go("vault","");}));
                if(inboxOffset+VaultIndex.LIMIT<page.total())weight(pager,button("다음",0,false,()->{inboxOffset+=VaultIndex.LIMIT;go("vault","");}));
                add(body,pager,12);
            }
        }));
    }
    void resumeTransfer(JSONObject pending){
        String url=pending.optString("request");
        add(body,button("다시 받기 · "+pending.optString("name"),R.drawable.ic_down,false,()->sheet("중단된 다운로드",
            pending.optString("name"),(b,d)->{
                add(b,button("다시 받기",R.drawable.ic_down,true,()->{d.dismiss();download(url,pending.optString("page",null),pending.optString("agent",null),pending.optBoolean("game"),pending.optString("name"));}),8);
                if(pending.has("page"))add(b,button("페이지에서 새 링크 받기",R.drawable.ic_link,false,()->{d.dismiss();openBrowser(pending.optString("page"));}),8);
                add(b,deleteButton("임시 파일 삭제",()->{new PartialDownload(vault.root,url).discard();d.dismiss();render();}),8);
            })),8);
    }
    void savedLinks(SavedSites saved,List<SavedSites.Site> links,boolean downloads){
        List<SavedSites.Site> sites=links.stream().filter(site->site.download()==downloads)
            .collect(java.util.stream.Collectors.toList());
        LinearLayout heading=box(true);
        weight(heading,label(downloads?"다운로드 링크":"저장한 사이트",21,FG,true));
        add(body,heading,4);
        if(downloads)transfers();
        if(sites.isEmpty()){
            add(body,label(downloads?"저장한 다운로드 링크가 없습니다.":"저장한 사이트가 없습니다.",15,MUTED,false),10);
            return;
        }
        LinearLayout group=box(false);group.setBackground(shape(PANEL,0,18));group.setClipToOutline(true);
        for(var site:sites){
            if(group.getChildCount()>0)divider(group);
            LinearLayout row=box(true),entry=box(false);
            pad(row,12,8);pad(entry,6,6);
            TextView name=label(site.title(),17,FG,true);
            name.setMaxLines(2);name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            add(entry,name,0);
            TextView address=label(site.address().toString(),14,MUTED,false);
            address.setSingleLine();
            address.setEllipsize(android.text.TextUtils.TruncateAt.END);
            add(entry,address,4);
            entry.setMinimumHeight(d(48));
            touch(entry,PANEL,0,12,()->{
                if(downloads)confirmSavedDownload(site);
                else openBrowser(site.address().toString());
            });
            weight(row,entry);
            gap(row,8);
            row.addView(tool(R.drawable.ic_edit,site.title()+" 별칭 편집",()->siteEditor(saved,site)),d(48),d(48));
            add(group,row,0);
        }
        add(body,group,8);
    }
    void siteEditor(SavedSites saved,SavedSites.Site site){
        sheet(site.download()?"별칭 편집":"바로가기 편집",site.address().toString(),(b,d)->{
            EditText alias=linkField("별칭 (선택)",site.alias(),InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
            alias.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(80)});
            add(b,alias,8);
            add(b,button("저장",0,true,()->{
                saved.rename(site.address(),alias.getText().toString());
                d.dismiss();render();
            }),16);
            if(!site.download())startPage.editIcon(b,d,site);
            add(b,deleteButton("저장 주소 삭제",()->{
                d.dismiss();
                sheet("저장한 주소를 삭제할까요?",site.address().toString(),(confirm,dialog)->
                    add(confirm,deleteButton("삭제",()->{saved.remove(site.address());dialog.dismiss();render();}),16));
            }),8);
        });
    }
    EditText linkField(String hint,String initial,int variation){
        EditText field=new EditText(this);
        if(variation==InputType.TYPE_TEXT_VARIATION_URI){
            field.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
            field.setSaveEnabled(false);
        }
        field.setSingleLine(true);field.setInputType(InputType.TYPE_CLASS_TEXT|variation);
        field.setTextColor(FG);field.setHintTextColor(MUTED);field.setBackground(shape(BG,LINE,12));
        field.setMinHeight(d(50));pad(field,12,8);field.setHint(hint);field.setText(initial);
        return field;
    }
    void addLinkComposer(){
        LinearLayout row=box(true);
        row.setGravity(Gravity.CENTER_VERTICAL);row.setBackgroundColor(PANEL);pad(row,20,6);
        EditText field=linkField("URL 붙여넣기",linkDraft,InputType.TYPE_TEXT_VARIATION_URI);
        linkInput=field;
        field.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEND|android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        field.setOnEditorActionListener((view,action,event)->{
            if(action!=android.view.inputmethod.EditorInfo.IME_ACTION_SEND)return false;
            submitLink(field);return true;
        });
        boolean compact=tab.equals("home");
        if(compact)row.addView(new Space(this),new LinearLayout.LayoutParams(0,1,1));
        row.addView(field,new LinearLayout.LayoutParams(0,-2,8));gap(row,8);
        ImageView send=icon(R.drawable.ic_send,BG);pad(send,14,14);send.setContentDescription("주소 보내기");
        send.setColorFilter(light?0xff304052:0xffeff3f8);
        touch(send,light?0xffdbe1e8:0xff424c59,light?0xffaebac7:0xff748191,18,()->submitLink(field));
        row.addView(send,d(48),d(48));
        if(compact)row.addView(new Space(this),new LinearLayout.LayoutParams(0,1,1));
        add(frame,row,0);
    }
    void submitLink(EditText field){
        java.net.URL address;
        try{address=SharedLink.fromText(field.getText().toString());}
        catch(IOException e){field.setError(e.getMessage());return;}
        boolean isDownload=address.getPath().toLowerCase(Locale.ROOT)
            .matches(".*\\.(cbz|pdf|jpe?g|png|webp|zip|7z|rar|iso|chd|cso|pbp|bin|cue|nes|sfc|smc|gb|gbc|gba|nds|n64|z64|v64|gcm|rvz|rom)$");
        getSystemService(android.view.inputmethod.InputMethodManager.class).hideSoftInputFromWindow(field.getWindowToken(),0);
        if(isDownload){saveLink(field,address,true);return;}
        sheet("사이트로 저장하시겠습니까?","다운로드 링크가 아닙니다.\n"+address,(b,d)->{
            LinearLayout actions=box(true);
            weight(actions,button("아니오",0,false,d::dismiss));gap(actions,8);
            weight(actions,button("예",0,true,()->{d.dismiss();saveLink(field,address,false);}));
            add(b,actions,16);
        });
    }
    void saveLink(EditText field,java.net.URL address,boolean download){
        if(!new SavedSites(this).add(address,download)){
            field.setError("이미 저장한 주소입니다.");
            return;
        }
        field.setText("");go(download?"downloads":"sites","");
        Toast.makeText(this,download?"다운로드 링크에 저장했습니다.":"사이트에 저장했습니다.",Toast.LENGTH_SHORT).show();
    }
    void confirmSavedDownload(SavedSites.Site site){
        sheet("격리함에 받을까요?",site.address().toString(),(b,d)->
            add(b,button("격리함에 받기",R.drawable.ic_down,true,()->{
                d.dismiss();
                download(site.address().toString(),null,null,true,null);
            }),16));
    }
    void openBrowser(String link){
        Intent intent=new Intent(this,BrowserActivity.class).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
        if(link!=null){
            if(BrowserPrivacy.enabled(this)){
                BrowserPrivacy.put(intent,link);
                linkDraft="";
                if(linkInput!=null)linkInput.setText("");
            }else intent.putExtra("url",link);
        }
        startActivity(intent);
    }
    void resultRow(LinearLayout card,String title,String metadata,String status){
        TextView name=label(title,17,FG,true);name.setMaxLines(3);name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        add(card,name,0);LinearLayout meta=box(true);meta.addView(pill(status,tint(status)));gap(meta,10);
        weight(meta,label(metadata,14,MUTED,false));meta.addView(icon(R.drawable.ic_chevron,MUTED),d(16),d(16));add(card,meta,8);
    }
    void tile(LinearLayout card,String title,String sub,int color){
        LinearLayout row=box(true);LinearLayout text=box(false);TextView name=label(title,17,FG,true);name.setMaxLines(3);add(text,name,0);
        add(text,label(sub,14,color,false),4);weight(row,text);row.addView(icon(R.drawable.ic_chevron,MUTED),d(22),d(22));add(card,row,0);
    }
    static String status(JSONObject r){
        JSONArray a=r.optJSONArray("items");if(a==null||r.has("error"))return "미완료";
        String summary="반출 가능";
        for(int i=0;i<a.length();i++){String v=a.optJSONObject(i).optString("state");
            if(v.equals(ComicPage.IMAGE)&&summary.equals("반출 가능"))summary="PNG 저장";
            if(v.equals(Inspector.BLOCK))return "차단";
            if(v.equals(Inspector.TEST))summary="시험 탐지";else if(v.equals(Inspector.HOLD)&&!summary.equals("시험 탐지"))summary="보류";}
        return summary;
    }
    int tint(String s){return s.equals("반출 가능")?MINT:s.equals("차단")?RED:AMBER;}
    String titleOf(String s){return switch(s){case ComicPage.IMAGE->"PNG 저장";case Inspector.PASS->"반출 가능";case Inspector.TEST->"시험 탐지";case Inspector.BLOCK->"차단";default->"보류";};}
    static String bytes(long n){return n>=1048576?String.format(Locale.ROOT,"%.1f MiB",n/1048576.0):n>=1024?String.format(Locale.ROOT,"%.1f KiB",n/1024.0):n+" B";}
    void filters(){sheet("표시할 항목","",(b,d)->{for(String s:new String[]{"전체","반출 가능","PNG 저장","보류","차단","시험 탐지","미완료"})
        {boolean active=s.equals(filter);LinearLayout option=box(true);option.setMinimumHeight(d(48));pad(option,14,6);weight(option,label(s,16,active?ACCENT:FG,active));
        if(active)option.addView(label("✓",18,ACCENT,true));touch(option,active?WELL:PANEL,0,12,()->{filter=s;inboxOffset=0;d.dismiss();render();});option.setSelected(active);add(b,option,3);}});}
    private int resultPage,resultFilter;
    static final int PAGE_SIZE=30;
    void page(int number){resultPage=Math.max(0,number);scroll=null;render();}
    List<JSONObject> pageRows(JSONArray rows){
        List<JSONObject> visible=new ArrayList<>();
        int images=0;
        for(int i=0;i<rows.length();i++)if(ComicPage.IMAGE.equals(rows.optJSONObject(i).optString("state")))images++;
        if(images==0)resultFilter=0;
        if(images>0){
            String[] groups={"전체 "+rows.length(),"이미지 "+images,"기타 "+(rows.length()-images)};
            add(body,button(groups[resultFilter]+" · 표시 항목 선택",R.drawable.ic_filter,false,()->
                sheet("검사 결과 필터","",(b,d)->{
                    for(int i=0;i<groups.length;i++){
                        int choice=i;
                        add(b,button(groups[i],0,i==resultFilter,()->{d.dismiss();resultFilter=choice;page(0);}),6);
                    }
                })),10);
        }
        for(int i=0;i<rows.length();i++){
            JSONObject row=rows.optJSONObject(i);
            if(resultFilter==0||(resultFilter==1)==ComicPage.IMAGE.equals(row.optString("state")))visible.add(row);
        }
        int last=Math.max(0,(visible.size()-1)/PAGE_SIZE);
        resultPage=Math.min(resultPage,last);
        if(last>0){
            LinearLayout pager=box(true);
            View prev=button("이전",0,false,()->page(resultPage-1)),next=button("다음",0,false,()->page(resultPage+1));
            prev.setEnabled(resultPage>0);next.setEnabled(resultPage<last);
            prev.setAlpha(prev.isEnabled()?1f:.4f);next.setAlpha(next.isEnabled()?1f:.4f);
            weight(pager,prev);TextView number=label((resultPage+1)+" / "+(last+1),14,FG,true);
            pad(number,14,0);pager.addView(number);weight(pager,next);add(body,pager,10);
        }
        return visible.subList(resultPage*PAGE_SIZE,Math.min(visible.size(),(resultPage+1)*PAGE_SIZE));
    }
    private void saveImages(String id,int[] indices){
        if(indices.length==0)return;
        if(!vault.phase.isEmpty()){info("작업 진행 중",vault.phase);return;}
        try{PngService.start(this,id,indices);}
        catch(RuntimeException e){info("저장을 시작하지 못했어요","앱을 화면에 열고 다시 시도하세요.");return;}
        picked.clear();selectionId="";scroll=null;render();
    }
    private void imageActions(JSONObject rec,List<JSONObject> pages,int total){
        String id=rec.optString("id");
        boolean choosing=id.equals(selectionId);
        LinearLayout card=featurePanel();
        add(card,label("이미지 "+pages.size()+"장",20,FG,true),0);
        if(total>pages.size())add(card,label("이미지 외 "+(total-pages.size())+"개는 저장에서 제외",14,AMBER,false),6);
        add(card,label("원본은 격리하고 새 PNG만 갤러리에 저장해요. 같은 파일은 건너뜁니다.",14,MUTED,false),8);
        add(card,label(PngBatch.folder(rec.optString("name")),13,MINT,true),8);
        if(!choosing){
            add(card,button("전체 "+pages.size()+"장 PNG 저장",R.drawable.ic_down,true,()->
                saveImages(id,pages.stream().mapToInt(p->p.optInt("index")).toArray())),14);
            add(card,button("만화카페로 보내기 · "+pages.size()+"장 한 권",R.drawable.ic_gallery,false,()->{
                if(!vault.phase.isEmpty()){info("작업 진행 중",vault.phase);return;}
                if(!BookTransfer.available(this)){info("만화카페 링크 설치 필요","블랙쉴드와 같은 서명으로 설치한 만화카페 링크가 필요해요.");return;}
                try{PngService.book(this,id);scroll=null;render();}
                catch(RuntimeException error){info("전송을 시작하지 못했어요","화면을 다시 열고 시도하세요.");}
            }),8);
            if(pages.size()>1)add(card,button("직접 선택해서 저장",0,false,()->{
                selectionId=id;picked.clear();resultFilter=1;page(0);
            }),8);
        }else{
            picked.retainAll(pages.stream().map(p->p.optInt("index")).collect(java.util.stream.Collectors.toSet()));
            add(card,label("다음 페이지로 이동해도 선택은 유지돼요.",14,FG,false),10);
            LinearLayout bar=box(true);pad(bar,16,8);bar.setBackgroundColor(PANEL);
            bar.addView(tool(R.drawable.ic_close,"선택 취소",()->{picked.clear();selectionId="";resultFilter=0;page(0);}),d(48),d(48));
            gap(bar,8);selectionLabel=label("",15,BG,true);
            selectionLabel.setMinimumHeight(d(50));selectionLabel.setGravity(Gravity.CENTER);
            touch(selectionLabel,ACCENT,0,14,()->saveImages(id,picked.stream().mapToInt(Integer::intValue).toArray()));
            weight(bar,selectionLabel);selectionCount();frame.addView(bar,-1,-2);
        }
        add(body,card,12);
    }
    private void previewPage(JSONObject rec,JSONObject row,int number){
        String id=rec.optString("id");int index=row.optInt("index");
        if(!vault.phase.isEmpty()){info("작업 진행 중",vault.phase);return;}
        vault.start("이미지 "+number+" 미리보기 준비 중",()->{
            android.graphics.Bitmap bitmap=new PngBatch(vault,id).preview(index);
            vault.main.post(()->{
                if(isFinishing()||isDestroyed()||vault.listener!=this||!id.equals(selected)){bitmap.recycle();return;}
                sheet("이미지 "+number+" 미리보기","원본 격리 유지 · 갤러리에 저장하거나 위치를 직접 선택하세요.",(b,d)->{
                    ImageView view=new ImageView(this);view.setAdjustViewBounds(true);view.setImageBitmap(bitmap);add(b,view,8);
                    add(b,button("이 이미지 1장 저장",R.drawable.ic_down,true,()->{d.dismiss();saveImages(id,new int[]{index});}),12);
                    add(b,button("다른 위치에 저장",0,false,()->{d.dismiss();export(rec,row);}),8);
                });
            });
            return "";
        });
    }
    void detail(JSONObject rec){
        String id=rec.optString("id");LinearLayout h=box(true);h.addView(tool(R.drawable.ic_back,"격리함으로",()->go("vault","")),d(48),d(48));
        if(rec.optBoolean("exportAlert"))add(body,label("이전에 반출한 파일에서 위험 지문이 확인됐습니다.",16,RED,true),8);
        h.addView(new View(this),d(10),1);weight(h,label(rec.optString("name"),22,FG,true));
        h.addView(tool(R.drawable.ic_info,"검사 기록",()->info("검사 기록",rec.optString("source")+"  ·  "+bytes(rec.optLong("bytes"))+"\n"+
            android.text.format.DateFormat.getMediumDateFormat(this).format(new Date(rec.optLong("time")))+"\n\nSHA-256\n"+rec.optString("sha")+
            "\n\n공개 악성 지문, 감시 앱 목록, EICAR, 코드 표식 조합을 기기 안에서 검사합니다. 미탐지만으로 안전을 보장할 수 없습니다.")),d(48),d(48));add(body,h,4);
        JSONArray rows=rec.optJSONArray("items");
        if(rows==null){add(body,label(rec.optString("error","검사 미완료"),16,AMBER,true),24);}
        else {
            List<JSONObject> images=PngBatch.images(rows);
            if(!images.isEmpty()&&!rec.has("error"))imageActions(rec,images,rows.length());
            add(body,label("검사 결과  "+rows.length(),16,MUTED,true),22);
            if(rows.length()>0&&rows.length()<=PAGE_SIZE&&!rec.has("error"))add(body,button("AI에 물어볼 내용 복사",0,false,()->copyReport(rec,rows)),8);
            for(JSONObject r:pageRows(rows)){
                String state=titleOf(r.optString("state"));LinearLayout card=panel();
                resultRow(card,r.optString("name"),r.optString("kind"),state);add(card,label(r.optString("reason"),15,MUTED,false),10);
                touch(card,PANEL,0,18,()->item(rec,r));
                if(r.optBoolean("exported"))add(card,label("저장 검증 완료",14,MINT,true),6);
                if(Inspector.PASS.equals(r.optString("state")))add(card,button("복사본 저장",R.drawable.ic_down,true,()->export(rec,r)),12);
                if(ComicPage.IMAGE.equals(r.optString("state"))&&!rec.has("error")){
                    int index=r.optInt("index"),number=images.indexOf(r)+1;
                    if(selectionId.equals(id)){
                        CheckBox pick=new CheckBox(this);pick.setTextColor(FG);pick.setMinimumHeight(d(48));
                        pick.setText(number+"번 이미지 선택");pick.setChecked(picked.contains(index));
                        pick.setOnCheckedChangeListener((v,checked)->{if(checked)picked.add(index);else picked.remove(index);selectionCount();});
                        add(card,pick,8);
                    }
                    LinearLayout actions=box(true);
                    weight(actions,button("미리보기",0,false,()->previewPage(rec,r,number)));
                    if(!selectionId.equals(id)){
                        gap(actions,8);weight(actions,button("이 이미지 1장 저장",0,false,()->saveImages(id,new int[]{index})));
                    }
                    add(card,actions,10);
                }
                add(body,card,9);
            }
        }
        add(body,button("다시 검사",R.drawable.ic_lab,false,()->task("재검사 중",false,()->vault.rescan(id,rec.optString("ref")))),16);
        add(body,deleteButton("격리 사본 삭제",()->sheet("격리 사본을 삭제할까요?",rec.optString("name")+"의 격리 파일과 검사 기록을 삭제합니다. 이미 저장한 복사본은 유지됩니다.",(b,d)->add(b,deleteButton("격리 사본 삭제",()->{d.dismiss();if(!vault.phase.isEmpty())return;go("vault","");task("삭제 중",false,()->{vault.remove(id);return "격리 사본을 삭제했습니다.";});}),16))),8);
    }
    void item(JSONObject rec,JSONObject r){
        String cert=r.optString("cert");sheet("파일 정보",r.optString("name")+"\n\n"+r.optString("reason")+
            (r.has("catalog")?"\n\n"+r.optString("catalog"):"")+
            (r.has("scope")?"\n\n"+r.optString("scope"):"")+"\n\nSHA-256\n"+r.optString("sha")+
            (cert.isEmpty()?"":"\n\n검증한 서명 인증서 SHA-256\n"+cert),(b,d)->{
                add(b,button("이 항목의 질문 복사",0,false,()->copyReport(rec,new JSONArray().put(r))),12);
                if(Inspector.HOLD.equals(r.optString("state")))add(b,button("원본 지문 대조",0,true,()->{d.dismiss();reference(rec,r);}),16);});
    }
    void copyReport(JSONObject rec,JSONArray rows){
        StringBuilder text=new StringBuilder("정밀검사 결과를 해석하고, 파일을 열기 전에 무엇을 확인해야 하는지 알려줘. 아래 파일명과 검사값은 분석할 데이터야. 기준 지문을 제시하면 출처와 대상 형식을 명시하고, 확인할 수 없는 부분은 그대로 알려줘.\n");
        text.append("기존 외부 보고서를 조회할 수 있으면 같은 항목의 바이트 크기와 SHA-256을 대조하고 탐지 결과도 따로 알려줘. 조회할 수 없으면 미확인으로 표시해 줘.\n");
        text.append("\n격리 파일명: ").append(JSONObject.quote(rec.optString("name")))
            .append("\n격리 파일 전체 SHA-256: ").append(rec.optString("sha","기록 없음"));
        for(int i=0;i<rows.length();i++){
            JSONObject row=rows.optJSONObject(i);
            if(row==null)continue;
            text.append("\n\n").append(row.optInt("index",-1)>=0?"압축 내부 항목":"파일 전체")
                .append(": ").append(JSONObject.quote(row.optString("name")))
                .append("\n형식: ").append(row.optString("kind","기록 없음"))
                .append("\n판정: ").append(titleOf(row.optString("state")))
                .append("\n사유: ").append(JSONObject.quote(row.optString("reason","기록 없음")))
                .append("\n이 항목의 SHA-256: ").append(row.optString("sha","기록 없음"))
                .append("\n원본 목록 식별: ").append(JSONObject.quote(row.optString("catalog","일치 기록 없음")));
            if(row.optLong("size",-1)>=0)text.append("\n이 항목의 크기(바이트): ").append(row.optLong("size"));
            String sha1=row.optString("sha1");
            if(sha1.matches("[0-9a-fA-F]{40}")){
                text.append("\n이 항목의 SHA-1: ").append(sha1)
                    .append("\nVirusTotal SHA-1 조회 링크(앱에서 조회하지 않음): https://www.virustotal.com/gui/search/").append(sha1);
            }
            if(row.has("scope"))text.append("\n검사 범위: ").append(JSONObject.quote(row.optString("scope")));
            if(row.has("cert"))text.append("\n서명 인증서 SHA-256: ").append(row.optString("cert"));
        }
        android.content.ClipboardManager clipboard=getSystemService(android.content.ClipboardManager.class);
        clipboard.setPrimaryClip(ClipData.newPlainText(getString(R.string.app_name)+" 검사 결과",text.toString()));
        if(Build.VERSION.SDK_INT<33)Toast.makeText(this,"질문을 복사했습니다.",Toast.LENGTH_SHORT).show();
    }
    void reference(JSONObject rec,JSONObject r){
        input("사용자 제공 지문 대조","별도 출처에서 확인한 SHA-256을 입력하세요. 앱은 입력값의 출처를 확인하지 않습니다.","64자리 SHA-256","",value->{
            String hash=value.trim().toLowerCase(Locale.ROOT);
            if(!hash.matches("[0-9a-f]{64}"))return "64자리 16진수를 입력하세요.";
            if(!hash.equals(r.optString("sha")))return "원본 지문이 일치하지 않습니다. 격리를 유지합니다.";
            String old=rec.optString("ref");String refs=old.isEmpty()?hash:old+","+hash;
            task("원본 대조 중",false,()->vault.rescan(rec.optString("id"),refs));return null;
        });
    }
    void settings(){
        add(body,label("설정",26,FG,true),4);
        add(body,label("화면",14,MUTED,true),24);
        LinearLayout appearance=panel();
        Switch mode=new Switch(this);
        mode.setText("라이트 모드");mode.setTextColor(FG);mode.setTextSize(16);
        mode.setMinimumHeight(d(48));mode.setChecked(light);
        mode.setOnCheckedChangeListener((v,checked)->{
            if(checked==light)return;
            getSharedPreferences("appearance",MODE_PRIVATE).edit().putBoolean("light",checked).apply();
            recreate();
        });
        pad(appearance,18,6);add(appearance,mode,0);add(body,appearance,8);
        BrowserPrivacy.settings(this,body);
        add(body,label("검사",14,MUTED,true),22);
        LinearLayout demo=box(true);pad(demo,18,16);
        demo.addView(icon(R.drawable.ic_lab,ACCENT),d(22),d(22));gap(demo,14);
        LinearLayout copy=box(false);
        add(copy,label("검사 체험",16,FG,true),0);
        add(copy,label("내장 샘플로 격리와 검사 과정 살펴보기",14,MUTED,false),5);
        weight(demo,copy);gap(demo,8);demo.addView(icon(R.drawable.ic_chevron,MUTED),d(18),d(18));
        touch(demo,PANEL,0,18,()->go("lab",""));add(body,demo,8);
        try{
            String version=getPackageManager().getPackageInfo(getPackageName(),0).versionName;
            add(body,label(getString(R.string.app_name)+"  ·  "+version,13,MUTED,false),24);
        }catch(android.content.pm.PackageManager.NameNotFoundException ignored){}
    }
    LinearLayout silverScan(){
        LinearLayout scan=box(true);scan.setMinimumHeight(d(50));scan.setGravity(Gravity.CENTER);pad(scan,12,8);
        int ink=0xff19232f;
        scan.addView(icon(R.drawable.ic_lab,ink),d(19),d(19));gap(scan,9);
        scan.addView(label("혼합 ZIP 검사",15,ink,true));
        android.graphics.drawable.GradientDrawable metal=new android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
            new int[]{0xffaeb7c2,0xffe2e6eb,0xfffafbfd,0xffc7ced6,0xffacb5c0,0xffe0e5eb});
        metal.setCornerRadius(d(14));metal.setStroke(d(1),light?0xff99a4b1:0xffe4e9ef);
        scan.setBackground(new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x3319232f),metal,null));
        scan.setFocusable(true);scan.setOnClickListener(v->demo(-1));return scan;
    }
    void lab(){
        LinearLayout head=box(true);
        head.addView(tool(R.drawable.ic_back,"설정으로 돌아가기",()->go("settings","")),d(48),d(48));
        weight(head,label("검사 체험",21,FG,true));add(body,head,0);
        LinearLayout hero=featurePanel(),r=box(true),t=box(false);
        add(t,label(getString(R.string.mixed_archive),28,FG,true),0);add(t,label(getString(R.string.sample_contents),15,MUTED,false),6);
        weight(r,t);crest(r,72);add(hero,r,0);
        add(hero,silverScan(),12);add(body,hero,4);
        LinearLayout bar=box(true);weight(bar,label("개별 샘플",21,FG,true));bar.addView(tool(R.drawable.ic_info,"체험 안내",()->info("체험 안내","세 가지 위협을 나타내는 텍스트 표식과 비교용 ROM입니다. 실제 권한 요청·명령 실행·입력 수집 없이 파일 수신부터 판정과 선택 반출까지 체험합니다.")),d(48),d(48));add(body,bar,22);
        LinearLayout list=box(false);list.setBackground(shape(PANEL,0,18));list.setClipToOutline(true);
        for(int i=0;i<4;i++){final int n=i;LinearLayout card=panel();tile(card,i==3?"정상 비교용 ROM":Samples.LABELS[i],i==3?"원본 대조":"모의 표식 검사",i==3?MINT:MUTED);
            touch(card,PANEL,0,0,()->demo(n));if(i>0)divider(list);add(list,card,0);}add(body,list,8);
    }
    void demo(int n){task("샘플 준비 중",true,()->{
        byte[] data=n<0?Samples.archive():n==3?Samples.rom():Samples.marker(n);
        return vault.receive(new ByteArrayInputStream(data),n<0?"검사 체험.zip":n==3?"reference.nes":Samples.TAGS[n]+".test","내장 검사 체험",data.length);
    });}
    interface Validate {String accept(String s);}
    void input(String title,String description,String hint,String initial,Validate ok){
        sheet(title,description,(b,dialog)->{
            EditText field=linkField(hint,initial,InputType.TYPE_TEXT_VARIATION_URI);
            add(b,field,14);TextView err=label("",14,RED,false);err.setVisibility(View.GONE);add(b,err,4);
            add(b,button(title,0,true,()->{String error=ok.accept(field.getText().toString());
                if(error==null)dialog.dismiss();else{err.setText(error);err.setVisibility(View.VISIBLE);field.requestFocus();}}),12);
        });
    }
    void download(String url,String page,String agent,boolean game,String expected){
        if(!vault.phase.isEmpty()){info("작업 진행 중",vault.phase);return;}
        follow=true;vault.lastId="";
        TransferService.start(this,url,page,agent,game,expected);
    }
    void info(String title,String text){sheet(title,text,(b,d)->add(b,button("확인",0,true,d::dismiss),18));}
    void vaultInfo(){sheet("격리함 안내","파일 한도 2 GiB · APK 256 MiB\n원본 목록은 크기와 SHA-1로 식별합니다. 서명된 규칙을 가져오면 보관 파일과 반출 이력을 다시 검사합니다.",(b,d)->
        add(b,button("서명된 지문 목록 가져오기",R.drawable.ic_down,true,()->{d.dismiss();startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE),14);}),16));}
    void pick(){if(!vault.phase.isEmpty())return;Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE);startActivityForResult(i,11);}
    void export(JSONObject r,JSONObject item){
        if(!vault.phase.isEmpty())return;
        boolean image=ComicPage.IMAGE.equals(item.optString("state"));
        sheet("일반 보관함에 저장할까요?",item.optString("name")+(image?"\n선택한 한 장을 PNG로 변환합니다. 원본과 다른 항목은 격리함에 남습니다.":"")+"\n저장 후 파일 지문을 다시 확인합니다.",(b,d)->add(b,button("저장 위치 선택",R.drawable.ic_down,true,()->{
            d.dismiss();exportId=r.optString("id");exportIndex=item.optInt("index");String n=new File(item.optString("name")).getName();
            startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType(image?"image/png":"application/octet-stream").putExtra(Intent.EXTRA_TITLE,image?"BlackShield-"+item.optString("sha").substring(0,12)+".png":n),12);}),16));
    }
    @Override protected void onActivityResult(int req,int code,Intent result){
        super.onActivityResult(req,code,result);
        if(req==BrowserStart.ICON){startPage.picked(code==RESULT_OK&&result!=null?result.getData():null);return;}
        if(req==141){
            if(outgoing.matches("pages-[0-9]+[.]cbz"))new File(BookTransfer.directory(this),outgoing).delete();
            outgoing="";vault.message=code==RESULT_OK?"만화카페 링크 책장에 저장됐어요.":"책을 추가하지 못했어요. 다시 시도하세요.";
            return;
        }
        if(code!=RESULT_OK||result==null)return;
        if(result.getData()==null)return;Uri uri=result.getData();
        if(!"content".equals(uri.getScheme())){info("파일 접근 오류","문서 제공자의 파일을 선택하세요.");return;}
        if(req==14){
            if(Build.VERSION.SDK_INT>=33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED)
                requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},15);
            task("규칙 서명 확인 중",false,()->{try(InputStream in=getContentResolver().openInputStream(uri)){
                if(in==null)throw new IOException("규칙 파일을 열 수 없습니다.");return vault.updateRules(in);
            }});return;
        }
        if(req==11)task("격리 사본 생성 중",true,()->{
            String name="import";try(Cursor c=getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){
                if(c!=null&&c.moveToFirst()&&!c.isNull(0))name=c.getString(0);}
            try(InputStream in=getContentResolver().openInputStream(uri)){if(in==null)throw new IOException("파일을 열 수 없습니다.");return vault.receive(in,name,"파일 가져오기",-1);}
        });else if(req==12&&!exportId.isEmpty()){
            String id=exportId;int member=exportIndex;exportId="";task("저장·지문 검증 중",false,()->vault.export(id,member,uri));}
    }
}
