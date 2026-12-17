package dev.dualos.aegis;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

final class BrowserTunnel implements Closeable {
    volatile String reason="";
    private final ServerSocket listener;
    private final Set<Socket> clients=ConcurrentHashMap.newKeySet();
    private final ThreadPoolExecutor pool=new ThreadPoolExecutor(0,56,15,TimeUnit.SECONDS,new SynchronousQueue<>());
    private final Semaphore slots=new Semaphore(24);
    final AtomicInteger resolved=new AtomicInteger(),split=new AtomicInteger(),failures=new AtomicInteger();
    BrowserTunnel()throws IOException{
        listener=new ServerSocket(0,48,InetAddress.getByAddress(new byte[]{127,0,0,1}));
        new Thread(this::accept,"BlackShield HTTPS").start();
    }
    int port(){return listener.getLocalPort();}
    boolean live(){return !listener.isClosed();}
    private void accept(){
        try{
            while(live()){
                Socket client=listener.accept();
                clients.add(client);
                if(!live()){drop(client);return;}
                if(!slots.tryAcquire(3,TimeUnit.SECONDS)){
                    reason="연결 대기 초과";failures.incrementAndGet();drop(client);continue;
                }
                try{pool.execute(()->serve(client));}
                catch(RejectedExecutionException e){slots.release();drop(client);}
            }
        }catch(IOException e){close();}
        catch(InterruptedException e){Thread.currentThread().interrupt();close();}
    }
    private void drop(Socket socket){
        clients.remove(socket);
        try{socket.close();}catch(IOException ignored){}
    }
    @Override public void close(){
        try{listener.close();}catch(IOException ignored){}
        pool.shutdownNow();
        resetConnections();
    }
    void resetConnections(){
        for(Socket socket:clients)drop(socket);
    }
    static String target(InputStream in)throws IOException{
        StringBuilder header=new StringBuilder();
        int end=0;
        for(int i=0;i<8192;i++){
            int c=in.read();
            if(c<0)throw new EOFException();
            header.append((char)c);
            end=end<<8|c;
            if(end==0x0d0a0d0a){
                String[] fields=header.substring(0,header.indexOf("\r\n")).split(" ",-1);
                if(fields.length!=3||!"CONNECT".equals(fields[0])||!fields[1].endsWith(":443")
                        ||!fields[2].matches("HTTP/1\\.[01]"))throw new IOException();
                String host=fields[1].substring(0,fields[1].length()-4);
                if(!SecureDns.domain(host))throw new IOException();
                return host;
            }
        }
        throw new IOException();
    }
    static boolean hello(InputStream in,OutputStream out,String host)throws IOException{
        DataInputStream input=new DataInputStream(in);
        byte[] head=new byte[5];
        input.readFully(head);
        int length=(head[3]&255)*256+(head[4]&255);
        if(head[0]!=22||head[1]!=3||length<4||length>16384)throw new IOException();
        byte[] data=new byte[length];
        input.readFully(data);
        if(data[0]!=1)throw new IOException();
        int start=new String(data,StandardCharsets.ISO_8859_1).indexOf(host);
        if(start<0){
            out.write(head);out.write(data);out.flush();return false;
        }
        int cut=start+host.length()/2;
        DataOutputStream output=new DataOutputStream(out);
        output.write(head,0,3);output.writeShort(cut);output.write(data,0,cut);output.flush();
        output.write(head,0,3);output.writeShort(length-cut);output.write(data,cut,length-cut);output.flush();
        return true;
    }
    private static void relay(InputStream input,Socket to,AtomicLong last)throws IOException{
        byte[] buffer=new byte[32768];
        OutputStream output=to.getOutputStream();
        while(true){
            int n;
            try{n=input.read(buffer);}
            catch(SocketTimeoutException timeout){
                if(System.nanoTime()-last.get()>=TimeUnit.SECONDS.toNanos(120))throw timeout;
                continue;
            }
            if(n<0)return;
            last.set(System.nanoTime());
            output.write(buffer,0,n);
        }
    }
    private Socket connect(Socket client,java.util.List<InetAddress> addresses)throws IOException{
        IOException error=new ConnectException();
        for(int i=0;i<Math.min(addresses.size(),3);i++){
            if(!live()||client.isClosed())throw new SocketException();
            Socket socket=new Socket();
            clients.add(socket);
            try{
                if(!live()||client.isClosed())throw new SocketException();
                socket.connect(new InetSocketAddress(addresses.get(i),443),3500);
                return socket;
            }catch(IOException e){drop(socket);error=e;}
        }
        throw error;
    }
    private void serve(Socket client){
        Socket connected=null;
        boolean ready=false;
        try{
            client.setSoTimeout(10000);
            InputStream input=new BufferedInputStream(client.getInputStream());
            String host=target(input);
            var addresses=SecureDns.lookup(host);
            resolved.incrementAndGet();
            if(!live())return;
            Socket remote=connect(client,addresses);
            connected=remote;
            remote.setTcpNoDelay(true);
            client.getOutputStream().write("HTTP/1.1 200 Connection Established\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
            if(hello(input,remote.getOutputStream(),host))split.incrementAndGet();
            AtomicLong last=new AtomicLong(System.nanoTime());
            remote.setSoTimeout(30000);client.setSoTimeout(30000);
            pool.execute(()->{
                try{relay(remote.getInputStream(),client,last);}
                catch(IOException ignored){}
                finally{drop(client);drop(remote);}
            });
            ready=true;
            relay(input,remote,last);
        }catch(IOException|RejectedExecutionException e){
            if(!ready&&live()){reason=e.getClass().getSimpleName();failures.incrementAndGet();}
        }finally{drop(client);if(connected!=null)drop(connected);slots.release();}
    }
}
