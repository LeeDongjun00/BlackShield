package dev.dualos.aegis;

import android.app.*;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.*;

class Surface extends androidx.activity.ComponentActivity {
    int BG=0xff101319, PANEL=0xff191e26, LINE=0xff303844, FG=0xffedf1f4, MUTED=0xffa8b2c0,
        ACCENT=0xffabd4e6, WELL=0xff242c37, MINT=0xff9edfc2, GREEN=0xff22342f, AMBER=0xffe6c694, RED=0xfff1aaa4;
    boolean light;
    final AppGuard guard=new AppGuard(this);
    void protect(){
        boolean secure=guard.enabled()||BrowserPrivacy.enabled(this)||getSharedPreferences("browser",0).getBoolean("secure",false);
        guard.protectSheets(secure);
        int flag=WindowManager.LayoutParams.FLAG_SECURE;
        if(secure)getWindow().addFlags(flag);else getWindow().clearFlags(flag);
        if(android.os.Build.VERSION.SDK_INT>=33)setRecentsScreenshotEnabled(!secure);
    }
    void onUnlocked(){}
    @Override protected void onStart(){super.onStart();guard.start();}
    @Override protected void onStop(){guard.stop();super.onStop();}
    @Override protected void onCreate(android.os.Bundle state){
        light=getSharedPreferences("appearance",MODE_PRIVATE).getBoolean("light",false);
        if(light){
            setTheme(R.style.BlackShieldLight);
            BG=0xfff2f5f8;PANEL=0xffffffff;LINE=0xffced6df;FG=0xff182433;MUTED=0xff526175;
            ACCENT=0xff245979;WELL=0xffe5ebf2;MINT=0xff12634c;GREEN=0xffdaf3e8;AMBER=0xff855000;RED=0xff992e32;
        }
        super.onCreate(state);protect();
    }
    int d(float n){return Math.round(n*getResources().getDisplayMetrics().density);}
    GradientDrawable shape(int color,int edge,int radius){
        GradientDrawable g=new GradientDrawable();g.setColor(color);g.setCornerRadius(d(radius));if(edge!=0)g.setStroke(d(1),edge);return g;
    }
    void touch(View v,int color,int edge,int radius,Runnable action){
        v.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33abd4e6),shape(color,edge,radius),null));
        v.setFocusable(true);v.setOnClickListener(x->action.run());
    }
    void pad(View v,int h,int t){v.setPadding(d(h),d(t),d(h),d(t));}
    LinearLayout box(boolean horizontal){LinearLayout b=new LinearLayout(this);b.setOrientation(horizontal?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);
        if(horizontal)b.setGravity(Gravity.CENTER_VERTICAL);return b;}
    void add(LinearLayout p,View v,int top){
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=d(top);p.addView(v,lp);
    }
    void weight(LinearLayout p,View v){p.addView(v,new LinearLayout.LayoutParams(0,-2,1));}
    TextView label(String s,int sp,int color,boolean bold){
        TextView t=new TextView(this);t.setText(s);t.setTextColor(color);t.setTextSize(sp);
        t.setTypeface(Typeface.create(bold?"sans-serif-medium":"sans-serif",Typeface.NORMAL));
        t.setIncludeFontPadding(false);t.setLineSpacing(d(2),1f);t.setGravity(Gravity.CENTER_VERTICAL);return t;
    }
    ImageView icon(int res,int color){ImageView v=new ImageView(this);v.setImageResource(res);if(color!=0)v.setColorFilter(color);return v;}
    ImageView tool(int res,String description,Runnable action){
        ImageView v=icon(res,MUTED);v.setContentDescription(description);pad(v,14,14);touch(v,Color.TRANSPARENT,0,24,action);return v;
    }
    LinearLayout button(String s,int res,boolean accent,Runnable run){
        LinearLayout b=box(true);b.setMinimumHeight(d(50));b.setGravity(Gravity.CENTER);pad(b,12,8);
        int color=accent?BG:FG;
        if(res!=0){b.addView(icon(res,color),d(19),d(19));b.addView(new View(this),d(9),1);}
        b.addView(label(s,15,color,true));touch(b,accent?ACCENT:WELL,0,14,run);return b;
    }
    LinearLayout panel(){LinearLayout b=box(false);b.setBackground(shape(PANEL,0,18));pad(b,18,16);return b;}
    LinearLayout deleteButton(String title,Runnable action){
        LinearLayout button=box(true);button.setGravity(Gravity.CENTER);button.setMinimumHeight(d(48));
        button.addView(label(title,15,RED,true));touch(button,light?0xffffe8e7:0xff302427,0,14,action);return button;
    }
    LinearLayout featurePanel(){
        LinearLayout card=panel();
        GradientDrawable g=new GradientDrawable(GradientDrawable.Orientation.TR_BL,
            light?new int[]{0xffdbe5ef,0xfff3f7fa,0xffffffff}:new int[]{0xff303f4e,0xff222c37,0xff1b222b});
        g.setCornerRadius(d(24));g.setStroke(d(1),light?LINE:0xff35424f);card.setBackground(g);pad(card,20,18);return card;
    }
    void divider(LinearLayout group){
        View line=new View(this);line.setBackgroundColor(LINE);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,d(1));lp.setMargins(d(16),0,d(16),0);group.addView(line,lp);
    }
    void gap(LinearLayout row,int width){row.addView(new View(this),d(width),1);}
    TextView pill(String title,int color){
        TextView text=label(title,13,color,true);pad(text,10,5);text.setBackground(shape(Color.argb(22,Color.red(color),Color.green(color),Color.blue(color)),0,20));
        return text;
    }
    void crest(LinearLayout row,int size){
        ImageView emblem=icon(R.drawable.emblem,0);
        emblem.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(emblem,d(size),d(size));
    }
    Dialog sheet(String title,String detail,java.util.function.BiConsumer<LinearLayout,Dialog> content){
        Dialog dialog=new Dialog(this);LinearLayout body=box(false);body.setBackground(shape(PANEL,LINE,26));pad(body,22,20);
        LinearLayout head=box(true);weight(head,label(title,21,FG,true));head.addView(tool(R.drawable.ic_close,"닫기",dialog::dismiss),d(48),d(48));add(body,head,0);
        if(!detail.isEmpty()){TextView text=label(detail,15,MUTED,false);text.setLineSpacing(d(4),1f);text.setTextIsSelectable(true);add(body,text,12);}
        content.accept(body,dialog);ScrollView scroll=new ScrollView(this);scroll.addView(body);dialog.setContentView(scroll);
        Window w=dialog.getWindow();w.setBackgroundDrawableResource(android.R.color.transparent);w.setGravity(Gravity.CENTER);w.setDimAmount(0.68f);
        if((getWindow().getAttributes().flags&WindowManager.LayoutParams.FLAG_SECURE)!=0)w.addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);dialog.show();guard.watch(dialog);
        w.setLayout(Math.min(getResources().getDisplayMetrics().widthPixels-d(32),d(460)),-2);return dialog;
    }
}
