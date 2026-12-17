package dev.dualos.aegis;

import android.app.Dialog;
import android.hardware.biometrics.*;
import android.os.CancellationSignal;
import android.view.*;
import android.widget.*;
import java.util.*;

final class AppGuard {
    private static final int AUTH=BiometricManager.Authenticators.BIOMETRIC_WEAK|
        BiometricManager.Authenticators.DEVICE_CREDENTIAL;
    private static final Set<AppGuard> visible=new HashSet<>();
    private static boolean unlocked;
    private final Surface a;
    private final Set<Dialog> sheets=Collections.newSetFromMap(new WeakHashMap<>());
    private Dialog gate;
    private CancellationSignal signal;

    AppGuard(Surface a){this.a=a;}
    boolean enabled(){return a.getSharedPreferences("browser",0).getBoolean("lock",false);}
    boolean blocked(){return enabled()&&!unlocked;}
    void start(){
        visible.add(this);
        a.protect();
        if(blocked())cover();
        else reveal();
    }
    void stop(){
        if(signal!=null){signal.cancel();signal=null;}
        visible.remove(this);
        if(visible.isEmpty())unlocked=false;
        if(enabled())hide();
        if(gate!=null){gate.dismiss();gate=null;}
    }
    private void hide(){
        a.findViewById(android.R.id.content).setVisibility(View.INVISIBLE);
        for(Dialog d:sheets)if(d.isShowing())d.hide();
    }
    void protectSheets(boolean secure){
        for(Dialog d:sheets){
            if(secure)d.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
            else d.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
        }
    }
    void watch(Dialog dialog){
        sheets.add(dialog);
        if(blocked())dialog.hide();
    }
    private void reveal(){
        if(gate!=null){gate.dismiss();gate=null;}
        a.findViewById(android.R.id.content).setVisibility(View.VISIBLE);
        for(Dialog d:sheets)if(d.getWindow().getDecorView().isAttachedToWindow())d.show();
    }
    private void cover(){
        hide();
        gate=new Dialog(a);
        gate.setCancelable(false);
        var box=a.box(false);
        box.setGravity(Gravity.CENTER);box.setBackgroundColor(a.BG);a.pad(box,32,32);
        a.add(box,a.label("BlackShield 잠김",22,a.FG,true),0);
        a.add(box,a.button("잠금 해제",R.drawable.ic_filter,true,()->authenticate(()->{})),22);
        a.add(box,a.button("앱 내려두기",0,false,()->a.moveTaskToBack(true)),12);
        gate.setContentView(box);
        gate.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        gate.show();gate.getWindow().setLayout(-1,-1);
    }
    void authenticate(Runnable done){
        if(signal!=null)return;
        if(a.getSystemService(BiometricManager.class).canAuthenticate(AUTH)!=BiometricManager.BIOMETRIC_SUCCESS){
            Toast.makeText(a,"기기 잠금이나 생체인증을 먼저 설정해 주세요.",Toast.LENGTH_LONG).show();return;
        }
        CancellationSignal request=new CancellationSignal();
        signal=request;
        new BiometricPrompt.Builder(a).setTitle("블랙쉴드 본인 확인").setAllowedAuthenticators(AUTH)
            .build().authenticate(request,a.getMainExecutor(),new BiometricPrompt.AuthenticationCallback(){
                @Override public void onAuthenticationError(int code,CharSequence message){
                    if(signal==request){signal=null;Toast.makeText(a,message,Toast.LENGTH_SHORT).show();}
                }
                @Override public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result){
                    if(signal!=request||!visible.contains(AppGuard.this)||a.isFinishing())return;
                    signal=null;unlocked=true;
                    done.run();
                    for(AppGuard guard:visible){guard.a.protect();guard.reveal();guard.a.onUnlocked();}
                }
            });
    }
}
