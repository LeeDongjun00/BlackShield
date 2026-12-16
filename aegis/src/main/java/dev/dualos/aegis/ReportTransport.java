package dev.dualos.aegis;

import java.io.*;
import java.nio.channels.FileChannel;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import org.json.JSONObject;

final class ReportTransport {
    static final int LIMIT=4*Inspector.MIB;
    static String pack(JSONObject result,FileChannel scratch)throws Exception{
        String json=result.toString();
        byte[] bytes=json.getBytes(StandardCharsets.UTF_8);
        if(bytes.length>LIMIT)throw new IOException("검사 보고서 크기 초과");
        if(bytes.length<=65536)return json;
        scratch.truncate(0);scratch.position(0);
        ByteBuffer data=ByteBuffer.wrap(bytes);
        while(data.hasRemaining())scratch.write(data);
        return new JSONObject().put("reportBytes",bytes.length)
            .put("digest",Inspector.hex(Inspector.digest().digest(bytes))).toString();
    }
    static JSONObject unpack(String response,File scratch)throws Exception{
        JSONObject result=new JSONObject(response);
        if(!result.has("reportBytes"))return result;
        int size=result.getInt("reportBytes");
        if(size<=65536||size>LIMIT||scratch.length()!=size)throw new IOException("검사 보고서 크기 오류");
        byte[] bytes=Files.readAllBytes(scratch.toPath());
        if(bytes.length!=size||!Inspector.hex(Inspector.digest().digest(bytes)).equals(result.getString("digest")))
            throw new IOException("검사 보고서 검증 실패");
        JSONObject report=new JSONObject(new String(bytes,StandardCharsets.UTF_8));
        if(report.getJSONArray("items").length()==0||!report.getString("sha").matches("[a-f0-9]{64}"))
            throw new IOException("검사 보고서 형식 오류");
        return report;
    }
}
