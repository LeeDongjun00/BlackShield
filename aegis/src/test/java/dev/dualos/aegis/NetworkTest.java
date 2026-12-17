package dev.dualos.aegis;

import java.io.*;
import java.nio.charset.StandardCharsets;
import org.junit.Test;
import static org.junit.Assert.*;

public class NetworkTest {
    private ByteArrayInputStream request(String request){
        return new ByteArrayInputStream((request+" HTTP/1.1\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
    }
    @Test public void limitedDestinations()throws Exception{
        assertEquals("example.org",BrowserTunnel.target(request("CONNECT example.org:443")));
        for(String bad:new String[]{"GET example.org:443","CONNECT localhost:443","CONNECT 127.0.0.1:443","CONNECT site.org:80","CONNECT x@abc.org:443","CONNECT [::1]:443"})
            assertThrows(IOException.class,()->BrowserTunnel.target(request(bad)));
        for(String ip:new String[]{"192.168.0.2","10.0.0.1","169.254.169.254","127.0.0.1","100.64.0.1","localhost","::1","300.0.2.2","192.0.0.1","192.0.2.1","198.51.100.1","203.0.113.1"})
            assertThrows(IOException.class,()->SecureDns.publicAddress(ip));
        assertEquals("1.1.1.1",SecureDns.publicAddress("1.1.1.1").getHostAddress());
    }
    @Test public void preservesTlsPayload()throws Exception{
        byte[] bytes="\001\000\000\013example.org".getBytes(StandardCharsets.US_ASCII);
        var record=new ByteArrayOutputStream();
        record.write(new byte[]{22,3,1,0,(byte)bytes.length});
        record.write(bytes);
        var out=new ByteArrayOutputStream();
        assertTrue(BrowserTunnel.hello(new ByteArrayInputStream(record.toByteArray()),out,"example.org"));
        var input=new DataInputStream(new ByteArrayInputStream(out.toByteArray()));
        var joined=new ByteArrayOutputStream();
        for(int i=0;i<2;i++){
            assertEquals(22,input.read());assertEquals(769,input.readUnsignedShort());
            joined.write(input.readNBytes(input.readUnsignedShort()));
        }
        assertEquals(-1,input.read());
        assertArrayEquals(bytes,joined.toByteArray());
        assertThrows(IOException.class,()->BrowserTunnel.hello(request("GET x"),out,"abc.org"));
    }
    @Test public void busyTunnelQueuesAndRecovers()throws Exception{
        try(var tunnel=new BrowserTunnel()){
            var clients=new java.util.ArrayList<java.net.Socket>();
            try{
                for(int i=0;i<25;i++)clients.add(new java.net.Socket("127.0.0.1",tunnel.port()));
                var waiting=clients.get(24);
                waiting.setSoTimeout(250);
                assertThrows(java.net.SocketTimeoutException.class,()->waiting.getInputStream().read());
                clients.get(0).close();
                waiting.setSoTimeout(3000);
                waiting.getOutputStream().write("GET / HTTP/1.0\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
                assertEquals(-1,waiting.getInputStream().read());
                assertTrue(tunnel.failures.get()>0);
                tunnel.resetConnections();
                assertTrue(tunnel.live());
            }finally{for(var client:clients)client.close();}
        }
    }
    @Test public void stopsListening()throws Exception{
        var tunnel=new BrowserTunnel();
        assertTrue(tunnel.live());
        tunnel.close();
        assertFalse(tunnel.live());
        assertThrows(IOException.class,()->new java.net.Socket("127.0.0.1",tunnel.port()));
    }
}
