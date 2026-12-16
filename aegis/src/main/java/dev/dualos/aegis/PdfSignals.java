package dev.dualos.aegis;

import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Pattern;

final class PdfSignals {
    private static final Pattern ESCAPE=Pattern.compile("#([0-9a-fA-F]{2})");
    private static final Pattern NAME=Pattern.compile("/([A-Za-z]{1,32})");
    private final Set<String> signals=new LinkedHashSet<>();
    private String tail="";
    private int remaining=16*Inspector.MIB;
    void accept(byte[] buf,int n){
        if(remaining<=0){signals.add("16 MiB 이후 미검사");return;}
        String raw=tail+new String(buf,0,Math.min(n,remaining),StandardCharsets.ISO_8859_1);
        remaining-=n;
        if(remaining<0)signals.add("16 MiB 이후 미검사");
        tail=raw.substring(Math.max(0,raw.length()-128));
        var escapes=ESCAPE.matcher(raw);
        StringBuffer decoded=new StringBuffer();
        while(escapes.find())escapes.appendReplacement(decoded,java.util.regex.Matcher.quoteReplacement(
            String.valueOf((char)Integer.parseInt(escapes.group(1),16))));
        escapes.appendTail(decoded);
        var matches=NAME.matcher(decoded);
        while(matches.find()){
            switch(matches.group(1)){
                case "JS","JavaScript"->signals.add("스크립트");
                case "EmbeddedFile","EmbeddedFiles","FileAttachment","EF","Filespec","AF"->signals.add("첨부파일");
                case "OpenAction","Launch","AA","RichMedia","SubmitForm"->signals.add("자동 동작 또는 외부 실행");
                case "Encrypt"->signals.add("암호화");
                case "ObjStm","FlateDecode","Filter"->signals.add("압축·필터 내부 미검사");
            }
        }
    }
    String reason(){
        return (signals.isEmpty()?"위험 표식 미발견":String.join(" · ",signals))+" · PDF 원시 표식만 검사, 내부 스트림 미검증";
    }
}
