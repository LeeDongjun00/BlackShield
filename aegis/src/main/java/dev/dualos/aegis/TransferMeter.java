package dev.dualos.aegis;

final class TransferMeter {
    private final long start,offset,total;
    private long last;
    TransferMeter(long start,long offset,long total){
        this.start=last=start;this.offset=offset;this.total=total;
    }
    String sample(long now,long received){
        if(now-last<300)return null;
        last=now;
        long speed=(received-offset)*1000/(now-start);
        String status=MainActivity.bytes(received)+" · "+MainActivity.bytes(speed)+"/s";
        if(total>0&&speed>0){
            long seconds=(total-received+speed-1)/speed;
            status+=" · "+(received*100/total)+"% · 약 "+seconds+"초 남음";
        }
        return status;
    }
}
