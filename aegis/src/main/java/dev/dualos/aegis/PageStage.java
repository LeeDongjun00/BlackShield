package dev.dualos.aegis;

import java.io.*;
import java.util.*;
import org.json.JSONObject;

final class PageStage extends OutputStream {
    private final OutputStream out;
    private final Set<Integer> wanted=new HashSet<>();
    private final IPageProgress progress;
    private long offset,start,encoding;
    void begin(){encoding=System.nanoTime();}
    long encodeTime(){return System.nanoTime()-encoding;}
    private int done;
    PageStage(OutputStream out,int[] selected,IPageProgress progress){
        this.out=out;this.progress=progress;
        for(int index:selected)wanted.add(index);
    }
    static OutputStream forPage(OutputStream out,int index,int extract){
        if(out instanceof PageStage pages)return pages.wanted.remove(index)?pages:null;
        return index==extract?out:null;
    }
    private void reserve(int length)throws IOException{
        if(offset-start+length>64L*Inspector.MIB||offset+length>8L*1024*Inspector.MIB)
            throw new IOException("PNG 용량 한도 초과 · 더 적은 장수를 선택하세요.");
    }
    @Override public void write(int value)throws IOException{reserve(1);out.write(value);offset++;}
    @Override public void write(byte[] data,int off,int len)throws IOException{
        reserve(len);out.write(data,off,len);offset+=len;
    }
    @Override public void flush()throws IOException{out.flush();}
    void finish(JSONObject row)throws Exception{
        row.put("pngOffset",start).put("pngBytes",offset-start);
        start=offset;
        if(progress!=null&&!progress.converted(++done))throw new IOException("PNG 저장 중지");
    }
}
