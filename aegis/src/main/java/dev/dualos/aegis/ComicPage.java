package dev.dualos.aegis;

import android.graphics.Bitmap;
import android.graphics.ImageDecoder;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.DigestOutputStream;
import java.util.Locale;
import java.util.zip.CRC32;
import org.json.JSONObject;

final class ComicPage {
    static final String IMAGE="image";
    static final int MAX_BYTES=12*Inspector.MIB;
    static final long MAX_PIXELS=12_000_000;
    static String type(String name){
        String suffix=name.substring(name.lastIndexOf('.')+1).toLowerCase(Locale.ROOT);
        return switch(suffix){case "jpg","jpeg"->"jpeg";case "png","webp"->suffix;default->"";};
    }
    static boolean executable(byte[] b){
        return b[0]=='M'&&b[1]=='Z'||b[0]==127||b[0]=='d'&&b[1]=='e'&&b[2]=='x'||b[0]=='#'&&b[1]=='!';
    }
    static boolean unsafeName(String path){
        return path.matches(".*[\\p{Cc}\\p{Cf}].*")||path.contains(":")||
            path.toLowerCase(Locale.ROOT).matches(".*\\.(exe|apk|msi|com|cmd|sh|bat|js|lnk|vbs|ps1|scr|dex|jar|dll)(\\..*)?");
    }
    static String signature(byte[] b){
        if(b.length>=12){
            if(b[0]==-1&&b[1]==-40&&b[2]==-1)return "jpeg";
            if(ByteBuffer.wrap(b).getLong()==0x89504e470d0a1a0aL)return "png";
            if(tag(b,0,"RIFF")&&tag(b,8,"WEBP"))return "webp";
        }
        return "";
    }
    static boolean tag(byte[] b,int start,String value){
        if(start+value.length()>b.length)return false;
        for(int i=0;i<value.length();i++)if(b[start+i]!=value.charAt(i))return false;
        return true;
    }
    private static int u16(byte[] b,int i){return (b[i]&255)*256+(b[i+1]&255);}
    private static boolean jpeg(byte[] b,int len){
        boolean scan=false;
        for(int i=2;i<len;){
            if(b[i++]!=-1){if(!scan)return false;continue;}
            while(i<len&&b[i]==-1)i++;
            if(i==len)return false;
            int m=b[i++]&255;
            if(m==217)return scan&&i==len;
            if(scan&&(m==0||m>=208&&m<=215))continue;
            if(m<192||m==216||i+2>len)return false;
            int n=u16(b,i);
            if(n<2||n>len-i)return false;
            scan=m==218;i+=n;
        }
        return false;
    }
    private static boolean png(byte[] b,int len){
        CRC32 crc=new CRC32();
        boolean data=false;
        ByteBuffer buf=ByteBuffer.wrap(b);
        for(int i=8;i<=len-12;){
            int size=buf.getInt(i);
            if(size<0||size>len-i-12)return false;
            if((i==8)!=tag(b,i+4,"IHDR")||i==8&&size!=13||tag(b,i+4,"acTL"))return false;
            crc.reset();crc.update(b,i+4,size+4);
            if((int)crc.getValue()!=buf.getInt(i+8+size))return false;
            if(tag(b,i+4,"IDAT"))data=true;
            if(tag(b,i+4,"IEND"))return data&&size==0&&i+12==len;
            i+=12+size;
        }
        return false;
    }
    private static boolean webp(byte[] b,int len){
        ByteBuffer buf=ByteBuffer.wrap(b).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        if(buf.getInt(4)!=len-8)return false;
        int count=0;
        for(int i=12;i<len;){
            if(len-i<8)return false;
            int n=buf.getInt(i+4);
            if(n<0||n+(n&1L)>len-i-8)return false;
            if(tag(b,i,"ANIM")||tag(b,i,"ANMF"))return false;
            if(tag(b,i,"VP8 ")||tag(b,i,"VP8L"))count++;
            i+=8+n+(n&1);
        }
        return count==1;
    }
    static boolean valid(String type,byte[] b,int size){
        if(!type.equals(signature(b)))return false;
        return switch(type){case "png"->png(b,size);case "webp"->webp(b,size);case "jpeg"->jpeg(b,size);default->false;};
    }
    static long inspect(JSONObject row,String type,byte[] data,int len,long remaining,OutputStream stage)throws Exception{
        if(!valid(type,data,len)){
            row.put("reason","이미지 형식 불일치 또는 손상 · 원본 격리");return 0;
        }
        Bitmap bitmap;
        long[] used={0};
        try{
            bitmap=ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(data,0,len).slice()),(decoder,info,source)->{
                int w=info.getSize().getWidth(),h=info.getSize().getHeight();
                long pixels=(long)w*h;
                if(w<1||h<1||w>16384||h>16384||pixels>MAX_PIXELS||pixels>remaining||info.isAnimated())
                    throw new IllegalArgumentException();
                used[0]=pixels;
                decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                decoder.setOnPartialImageListener(error->false);
            });
        }catch(IOException|RuntimeException invalid){
            row.put("reason","이미지 디코딩 실패 또는 픽셀 한도 초과");return used[0];
        }
        try{
            if(used[0]==0||used[0]!=(long)bitmap.getWidth()*bitmap.getHeight()){
                row.put("reason","이미지 크기 검증 실패");return used[0];
            }
            if(stage!=null){
                var digest=Inspector.digest();
                var out=new DigestOutputStream(stage,digest);
                if(stage instanceof PageStage pages)pages.begin();
                if(!bitmap.compress(Bitmap.CompressFormat.PNG,100,out))throw new IOException("PNG 변환 실패");
                out.flush();row.put("pngSha",Inspector.hex(digest.digest()));
            }
            row.put("state",IMAGE).put("kind",type.toUpperCase(Locale.ROOT))
                .put("reason",bitmap.getWidth()+" × "+bitmap.getHeight()+" · 원본은 격리하고 화면만 PNG로 저장");
            return used[0];
        }finally{bitmap.recycle();}
    }
}
