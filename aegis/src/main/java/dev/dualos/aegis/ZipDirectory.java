package dev.dualos.aegis;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.SeekableByteChannel;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.ZipEntry;

final class ZipDirectory {
    private static ByteBuffer read(SeekableByteChannel ch,long at,int count)throws IOException{
        if(at<0||at+count>ch.size())throw new IOException("ZIP 경계 오류");
        ByteBuffer b=ByteBuffer.allocate(count).order(ByteOrder.LITTLE_ENDIAN);
        ch.position(at);
        while(b.hasRemaining())if(ch.read(b)<=0)throw new IOException("ZIP 읽기 오류");
        return b;
    }
    private static long num(ByteBuffer b,int at){return Integer.toUnsignedLong(b.getInt(at));}
    private static int small(ByteBuffer b,int at){return b.getShort(at)&65535;}
    static void verify(SeekableByteChannel ch,List<ZipEntry> entries,long start,long end)throws IOException{
        long cursor=start,offset=0;
        for(ZipEntry entry:entries){
            ByteBuffer c=read(ch,cursor,46),local=read(ch,offset,30);
            int flags=small(c,8);
            byte[] name=entry.getName().getBytes(StandardCharsets.UTF_8);
            if(c.getInt(0)!=0x02014b50||local.getInt(0)!=0x04034b50||num(c,42)!=offset||
                    (flags&0x2041)!=0||flags!=small(local,6)||small(c,34)!=0||
                    small(c,10)!=entry.getMethod()||small(local,8)!=entry.getMethod()||
                    num(c,16)!=entry.getCrc()||num(c,20)!=entry.getCompressedSize()||num(c,24)!=entry.getSize()||
                    small(c,28)!=name.length||small(local,26)!=name.length||
                    !Arrays.equals(name,read(ch,cursor+46,name.length).array())||
                    !Arrays.equals(name,read(ch,offset+30,name.length).array())||
                    ((small(c,40)&0xf000)==0xa000))
                throw new IOException("ZIP 중앙 목록과 내부 항목 불일치");
            cursor+=46L+name.length+small(c,30)+small(c,32);
            offset+=30L+name.length+small(local,28)+entry.getCompressedSize();
            if((flags&8)!=0){
                ByteBuffer desc=read(ch,offset,16);
                int pos=desc.getInt(0)==0x08074b50?4:0;
                if(num(desc,pos)!=entry.getCrc()||num(desc,pos+4)!=entry.getCompressedSize()||num(desc,pos+8)!=entry.getSize())
                    throw new IOException("ZIP 데이터 길이 불일치");
                offset+=pos+12;
            }
        }
        if(cursor!=end||offset!=start)throw new IOException("ZIP 디렉터리 길이 불일치");
    }
}
