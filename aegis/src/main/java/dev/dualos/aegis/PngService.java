package dev.dualos.aegis;

import android.app.*;
import android.content.*;
import android.os.*;

public final class PngService extends Service {
    private static final String CHANNEL="png_export";
    private volatile boolean cancelled;
    private volatile long lastUpdate;
    private NotificationManager manager;
    private Vault vault;
    private boolean running;
    static void book(Context context,String id){
        context.startForegroundService(new Intent(context,PngService.class).putExtra("record",id).putExtra("book",true));
    }
    static void start(Context context,String id,int[] indices){
        context.startForegroundService(new Intent(context,PngService.class).putExtra("record",id).putExtra("pages",indices));
    }
    private Notification notification(String phase,int done,int total){
        PendingIntent open=PendingIntent.getActivity(this,20,new Intent(this,MainActivity.class)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this,CHANNEL).setSmallIcon(R.drawable.ic_down)
            .setContentTitle("블랙쉴드 · "+phase).setContentText(done+" / "+total+"장")
            .setProgress(total,done,false).setOnlyAlertOnce(true).setOngoing(true).setContentIntent(open).build();
    }
    private boolean progress(String phase,int done,int total){
        if(cancelled)return false;
        vault.pngTotal=total;vault.pngDone=done;
        vault.transfer(phase+"  "+done+" / "+total+"장");
        long now=SystemClock.elapsedRealtime();
        if(now-lastUpdate>=500||done==total){
            lastUpdate=now;
            if(manager.areNotificationsEnabled())manager.notify(20,notification(phase,done,total));
        }
        return true;
    }
    @Override public int onStartCommand(Intent intent,int flags,int startId){
        if(running)return START_NOT_STICKY;
        int[] pages=intent==null?null:intent.getIntArrayExtra("pages");
        boolean book=intent!=null&&intent.getBooleanExtra("book",false);
        if(!book&&(pages==null||pages.length==0)){stopSelf();return START_NOT_STICKY;}
        manager=getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel(CHANNEL,"PNG 저장",NotificationManager.IMPORTANCE_LOW));
        vault=Vault.get(this);
        startForeground(20,notification("이미지 확인 중",0,book?0:pages.length));
        running=true;
        if(!vault.start("이미지 확인 중",()->{
            try{
                PngBatch batch=new PngBatch(vault,intent.getStringExtra("record"));
                if(!book)return batch.save(pages,this::progress);
                vault.readyBook=batch.book(this::progress);
                return "만화카페 링크로 보낼 준비가 됐어요.";
            }
            finally{vault.pngTotal=0;vault.pngDone=0;stopSelf();}
        })){
            android.widget.Toast.makeText(this,"진행 중인 작업이 끝나면 다시 시도하세요.",android.widget.Toast.LENGTH_SHORT).show();
            stopSelf();
        }
        return START_NOT_STICKY;
    }
    @Override public void onTimeout(int id,int type){cancelled=true;stopSelf();}
    @Override public void onDestroy(){cancelled=true;super.onDestroy();}
    @Override public IBinder onBind(Intent intent){return null;}
}
