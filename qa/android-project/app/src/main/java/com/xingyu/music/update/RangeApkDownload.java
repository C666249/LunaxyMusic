package com.xingyu.music.update;

import java.io.*;
import java.net.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.util.function.BooleanSupplier;

/** Range-aware private-cache download. No unauthenticated mirror, no APK execution here.
 * A part's length is the committed prefix of that exact manifest SHA and byte interval.
 * Only the final complete SHA-256 is trusted for installation. */
final class RangeApkDownload {
    interface Connector { HttpURLConnection open(long start,long end,boolean range) throws Exception; }
    interface Observer { void update(Snapshot s); }
    static final class Snapshot {
        final int lanes; final long[] got,length; final String[] status;
        final long received,total,bytesPerSecond; final String stage;
        Snapshot(int lanes,long[] got,long[] length,String[] status,long received,long total,long speed,String stage){
            this.lanes=lanes;this.got=got;this.length=length;this.status=status;this.received=received;this.total=total;this.bytesPerSecond=speed;this.stage=stage;
        }
    }
    private static final int ATTEMPTS=3;
    private static final long LOW_WINDOW_MS=20000, LOW_BYTES=160*1024;
    private final File dir;private final long size;private final String sha;private final Connector connector;
    private final Observer observer;private final BooleanSupplier cancelled;
    private final AtomicBoolean stopped=new AtomicBoolean();
    private final Set<HttpURLConnection> active=Collections.newSetFromMap(new ConcurrentHashMap<>());
    private final AtomicLongArray got=new AtomicLongArray(4);
    private final AtomicReferenceArray<String> state=new AtomicReferenceArray<>(4);
    private final long[] lengths=new long[4], starts=new long[4];
    private int lanes=1;private boolean ranges;private long lastTime,lastBytes,speed;
    RangeApkDownload(File dir,long size,String sha,Connector connector,Observer observer,BooleanSupplier cancelled){
        this.dir=dir;this.size=size;this.sha=sha;this.connector=connector;this.observer=observer;this.cancelled=cancelled;
        for(int i=0;i<4;i++)state.set(i,"等待");
    }
    static long start(long size,int lanes,int i){return size*i/lanes;}
    static long length(long size,int lanes,int i){return start(size,lanes,i+1)-start(size,lanes,i);}
    static boolean validRange(String header,long start,long end,long size){
        return ("bytes "+start+"-"+end+"/"+size).equals(header==null?"":header.trim().toLowerCase(Locale.ROOT));
    }
    private void check() throws IOException {
        if(stopped.get()||cancelled.getAsBoolean()||Thread.currentThread().isInterrupted())throw new IOException("已暂停，已下载分段保留");
    }
    private void close(HttpURLConnection c){if(c!=null){active.remove(c);c.disconnect();}}
    void stop(){stopped.set(true);for(HttpURLConnection c:active)c.disconnect();}
    private HttpURLConnection connect(long a,long b,boolean range)throws Exception{
        check();HttpURLConnection c=connector.open(a,b,range);active.add(c);
        try{check();return c;}catch(Exception e){close(c);throw e;}
    }
    private boolean probe()throws Exception{
        Exception failure=null;
        for(int attempt=0;attempt<ATTEMPTS;attempt++){
            HttpURLConnection c=null;
            try{
                c=connect(0,0,true);int status=c.getResponseCode();
                if(status==206){if(!validRange(c.getHeaderField("Content-Range"),0,0,size))throw new IOException("Range 探测返回的区间不正确");return true;}
                if(status==200)return false;
                throw new IOException("下载探测 HTTP "+status);
            }catch(Exception e){failure=e;check();if(attempt+1<ATTEMPTS)Thread.sleep(400L*(attempt+1));}
            finally{close(c);}
        }
        throw new IOException("无法建立下载连接："+describe(failure),failure);
    }
    private File part(int i){return new File(dir,(ranges?"range-":"single-")+i+".part");}
    private long total(){long n=0;for(int i=0;i<lanes;i++)n+=got.get(i);return n;}
    private void emit(String stage,boolean reset){
        long now=System.nanoTime()/1000000L,n=total();
        if(reset||lastTime==0||n<lastBytes){speed=0;lastTime=now;lastBytes=n;}
        else if(now-lastTime>=350){long delta=n-lastBytes;long current=delta*1000/Math.max(1,now-lastTime);speed=delta==0?0:speed==0?current:(speed*2+current)/3;lastBytes=n;lastTime=now;}
        long[] a=new long[lanes],b=new long[lanes];String[] s=new String[lanes];
        for(int i=0;i<lanes;i++){a[i]=got.get(i);b[i]=lengths[i];s[i]=state.get(i);}
        observer.update(new Snapshot(lanes,a,b,s,n,size,speed,stage));
    }
    private void init()throws IOException{
        if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException("无法创建安装包缓存目录");
        for(int i=0;i<lanes;i++){
            starts[i]=start(size,lanes,i);lengths[i]=length(size,lanes,i);
            File p=part(i);
            if(p.length()>lengths[i]||!ranges&&p.length()!=lengths[i]){
                if(p.exists()&&!p.delete())throw new IOException("无法重置无效缓存");
            }
            got.set(i,p.length());state.set(i,p.length()==lengths[i]?"完成":p.length()>0?"等待续传":"等待");
        }
    }
    File fetch()throws Exception{
        check();lengths[0]=size;emit("检测服务器分段能力",true);
        // A complete local set needs no extra network, even when the connection is now offline.
        boolean complete=true;
        for(int i=0;i<4;i++)if(new File(dir,"range-"+i+".part").length()!=length(size,4,i))complete=false;
        if(complete&&size>=4)ranges=true;
        else if(new File(dir,"single-0.part").length()==size)ranges=false;
        else ranges=probe()&&size>=4;
        lanes=ranges?4:1;init();emit(ranges?"四线程并行下载":"单线程兼容下载",true);
        ExecutorService pool=Executors.newFixedThreadPool(lanes);
        CompletionService<Void> completion=new ExecutorCompletionService<>(pool);
        try{
            for(int i=0;i<lanes;i++){final int k=i;completion.submit(()->{transfer(k);return null;});}
            int done=0;
            while(done<lanes){
                check();Future<Void> result=completion.poll(500,TimeUnit.MILLISECONDS);
                if(result!=null){try{result.get();}catch(ExecutionException e){Throwable cause=e.getCause();throw new IOException(describe(cause),cause);}done++;}
                emit(ranges?"四线程并行下载":"单线程兼容下载",false);
            }
        }finally{
            stop();pool.shutdownNow();
            if(!pool.awaitTermination(35,TimeUnit.SECONDS))throw new IOException("下载连接仍在关闭，请稍后重试");
        }
        // stopped only prevents further network transfers. Explicit user cancellation remains checked.
        if(cancelled.getAsBoolean())throw new IOException("已暂停，已下载分段保留");
        emit("正在合并并校验 SHA-256",false);
        File apk=new File(dir,"verified.apk");MessageDigest digest=MessageDigest.getInstance("SHA-256");
        long total=0;
        try(OutputStream out=new BufferedOutputStream(new FileOutputStream(apk))){
            byte[] buf=new byte[65536];
            for(int i=0;i<lanes;i++){
                if(part(i).length()!=lengths[i])throw new IOException("分段 "+(i+1)+" 长度不符");
                try(InputStream in=new BufferedInputStream(new FileInputStream(part(i)))){
                    int n;while((n=in.read(buf))!=-1){if(cancelled.getAsBoolean())throw new IOException("已暂停，已下载分段保留");out.write(buf,0,n);digest.update(buf,0,n);total+=n;}
                }
            }
        }catch(Exception e){apk.delete();throw e;}
        if(total!=size||!sha.equals(hex(digest.digest()))){
            apk.delete();clear(dir);throw new IOException("APK SHA-256 或长度不匹配，已清理错误缓存；请重新下载");
        }
        return apk;
    }
    private void transfer(int lane)throws Exception{
        File p=part(lane);Exception last=null;
        for(int attempt=0;attempt<ATTEMPTS;attempt++){
            check();long offset=p.length();
            if(offset==lengths[lane]){got.set(lane,offset);state.set(lane,"完成");return;}
            if(!ranges&&offset>0){try(RandomAccessFile reset=new RandomAccessFile(p,"rw")){reset.setLength(0);}offset=0;got.set(lane,0);}
            HttpURLConnection c=null;
            try{
                state.set(lane,attempt==0?(offset>0?"续传中":"连接中"):"重连 "+attempt+"/"+(ATTEMPTS-1));
                long from=starts[lane]+offset,end=starts[lane]+lengths[lane]-1;
                c=connect(from,end,ranges);int status=c.getResponseCode();
                if(ranges&&(status!=206||!validRange(c.getHeaderField("Content-Range"),from,end,size)))throw new IOException("分段响应不匹配（HTTP "+status+"）");
                if(!ranges&&status!=200)throw new IOException("下载 HTTP "+status);
                String encoding=c.getHeaderField("Content-Encoding");
                if(encoding!=null&&!encoding.isEmpty()&&!"identity".equalsIgnoreCase(encoding))throw new IOException("服务器返回不支持的压缩编码");
                long expected=lengths[lane]-offset,declared=c.getContentLengthLong();
                if(declared>=0&&declared!=expected)throw new IOException("响应长度与分段不符");
                state.set(lane,"下载中");
                try(InputStream in=c.getInputStream();RandomAccessFile out=new RandomAccessFile(p,"rw")){
                    out.seek(offset);byte[] buf=new byte[65536];long window=System.nanoTime()/1000000L,windowBytes=offset;
                    while(offset<lengths[lane]){
                        check();int n=in.read(buf,0,(int)Math.min(buf.length,lengths[lane]-offset));
                        if(n<0)throw new EOFException("连接提前结束");
                        if(n==0)continue;
                        out.write(buf,0,n);offset+=n;got.set(lane,offset);
                        long now=System.nanoTime()/1000000L;
                        if(now-window>=LOW_WINDOW_MS){
                            if(offset<lengths[lane]&&offset-windowBytes<LOW_BYTES)throw new IOException("持续低速，自动重连");
                            window=now;windowBytes=offset;
                        }
                    }
                    // Content-Length or validated Range defines the exact accepted interval.
                    // An unexpected trailing byte is never appended; final SHA covers all accepted bytes.
                }
                state.set(lane,"完成");return;
            }catch(Exception e){
                last=e;state.set(lane,"重试："+describe(e));check();
                if(attempt+1<ATTEMPTS)Thread.sleep(500L*(attempt+1));
            }finally{close(c);}
        }
        state.set(lane,"失败："+describe(last));throw new IOException("线路 "+(lane+1)+"："+describe(last),last);
    }
    static String describe(Throwable e){
        if(e==null)return "未知错误";
        if(e instanceof SocketTimeoutException)return "网络读取或连接超时";
        if(e instanceof UnknownHostException)return "无法解析下载服务器";
        if(e instanceof javax.net.ssl.SSLException)return "HTTPS 安全连接失败";
        String s=e.getMessage();
        if(s==null||s.isEmpty())s=e.getClass().getSimpleName();
        s=s.replaceAll("https?://\\S+","[下载地址]").replaceAll("[\\r\\n]+"," ");
        return s.length()>160?s.substring(0,160):s;
    }
    private static String hex(byte[] bytes){StringBuilder out=new StringBuilder();for(byte b:bytes)out.append(String.format(Locale.ROOT,"%02x",b&255));return out.toString();}
    static void clear(File dir){File[] files=dir.listFiles();if(files!=null)for(File f:files)if(f.isFile())f.delete();dir.delete();}
}
