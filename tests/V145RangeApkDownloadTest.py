from pathlib import Path
import subprocess,tempfile
root=Path(__file__).resolve().parents[1]
p=root/'app/src/main/java/com/xingyu/music/update'
with tempfile.TemporaryDirectory() as tmp:
    src=Path(tmp)/'RangeDownloadCheck.java'
    src.write_text(r'''package com.xingyu.music.update;
import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import com.sun.net.httpserver.*;

public final class RangeDownloadCheck {
 static void ck(boolean b,String message){if(!b)throw new AssertionError(message);}
 static final byte[] data=new byte[262147];
 static final AtomicInteger mode=new AtomicInteger(), broken=new AtomicInteger(), ranges=new AtomicInteger();
 static final Set<Long> offsets=Collections.newSetFromMap(new ConcurrentHashMap<>());
 static final CountDownLatch four=new CountDownLatch(4);
 static final AtomicInteger simultaneous=new AtomicInteger();
 static void serve(HttpExchange x)throws IOException{
  try{
   String range=x.getRequestHeaders().getFirst("Range");
   if(mode.get()==1||range==null){x.sendResponseHeaders(200,data.length);x.getResponseBody().write(data);return;}
   String[] parts=range.substring(6).split("-");int a=Integer.parseInt(parts[0]),b=Integer.parseInt(parts[1]);
   if(a==0&&b==0){x.getResponseHeaders().set("Content-Range","bytes 0-0/"+data.length);x.sendResponseHeaders(206,1);x.getResponseBody().write(data,0,1);return;}
   ranges.incrementAndGet();offsets.add((long)a);
   if(mode.get()==0&&four.getCount()>0){
    simultaneous.incrementAndGet();four.countDown();
    try{if(!four.await(4,TimeUnit.SECONDS))throw new IOException("four lanes not concurrently requested");}catch(InterruptedException e){throw new IOException(e);}
   }
   x.getResponseHeaders().set("Content-Range","bytes "+(mode.get()==2?a+1:a)+"-"+b+"/"+data.length);
   x.sendResponseHeaders(206,b-a+1);
   if(mode.get()==0&&a==1234&&broken.getAndIncrement()==0){x.getResponseBody().write(data,a,1024);return;}
   x.getResponseBody().write(data,a,b-a+1);
  }finally{x.close();}
 }
 static String digest(byte[] data)throws Exception{
  return java.util.HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
 }
 static RangeApkDownload task(File dir,String url,String sha,ArrayList<RangeApkDownload.Snapshot> snapshots,java.util.function.BooleanSupplier cancel){
  return new RangeApkDownload(dir,data.length,sha,(a,b,range)->{
   HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();
   c.setConnectTimeout(1500);c.setReadTimeout(1500);c.setRequestProperty("Accept-Encoding","identity");
   if(range)c.setRequestProperty("Range","bytes="+a+"-"+b);return c;
  },snapshots::add,cancel);
 }
 static boolean failed(RangeApkDownload d,String expected)throws Exception{
  try{d.fetch();return false;}catch(IOException e){return e.getMessage().contains(expected);}
 }
 public static void main(String[] args)throws Exception{
  new Random(41).nextBytes(data);
  HttpServer server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
  ExecutorService pool=Executors.newCachedThreadPool();server.setExecutor(pool);server.createContext("/apk",RangeDownloadCheck::serve);server.start();
  try{
   File root=new File(args[0]);String url="http://127.0.0.1:"+server.getAddress().getPort()+"/apk",sha=digest(data);
   File parallel=new File(root,"parallel");ck(parallel.mkdirs(),"dir");
   Files.write(new File(parallel,"range-0.part").toPath(),Arrays.copyOfRange(data,0,1234));
   ArrayList<RangeApkDownload.Snapshot> snapshots=new ArrayList<>();
   File apk=task(parallel,url,sha,snapshots,()->false).fetch();
   ck(Arrays.equals(Files.readAllBytes(apk.toPath()),data),"assembled bytes");
   ck(four.getCount()==0&&simultaneous.get()==4,"actual parallel requests");
   ck(offsets.contains(1234L),"resume prefix");
   ck(ranges.get()>=5,"retry truncated response");
   ck(snapshots.stream().anyMatch(s->s.lanes==4),"four-lane mode");
   ck(snapshots.get(snapshots.size()-1).received==data.length,"real byte total");
   // All completed segments can be reused without another network request.
   int old=ranges.get();task(parallel,url,sha,new ArrayList<>(),()->false).fetch();ck(old==ranges.get(),"completed cache reused");
   mode.set(1);ArrayList<RangeApkDownload.Snapshot> single=new ArrayList<>();
   File one=task(new File(root,"single"),url,sha,single,()->false).fetch();
   ck(Arrays.equals(Files.readAllBytes(one.toPath()),data),"fallback bytes");
   ck(single.stream().anyMatch(s->s.stage.contains("单线程兼容")),"truthful fallback mode");
   mode.set(2);ck(failed(task(new File(root,"invalid"),url,sha,new ArrayList<>(),()->false),"分段响应不匹配"),"invalid range refused");
   mode.set(1);File bad=new File(root,"bad");
   ck(failed(task(bad,url,"0".repeat(64),new ArrayList<>(),()->false),"SHA-256"),"wrong digest refused");ck(!bad.exists(),"corrupt cache removed");
   ck(failed(task(new File(root,"cancel"),url,sha,new ArrayList<>(),()->true),"已暂停"),"cancel never succeeds");
   for(int i=0;i<4;i++)ck(RangeApkDownload.start(data.length,4,i)+RangeApkDownload.length(data.length,4,i)==RangeApkDownload.start(data.length,4,i+1),"no gap");
  }finally{server.stop(0);pool.shutdownNow();}
  System.out.println("PASS: real HTTP four lanes, resume, truncated retry, fallback, invalid range, SHA, pause");
 }
}
''',encoding='utf-8')
    subprocess.run(['javac','--add-modules','jdk.httpserver','-encoding','UTF-8','-d',tmp,str(p/'RangeApkDownload.java'),str(src)],check=True)
    subprocess.run(['java','--add-modules','jdk.httpserver','-cp',tmp,'com.xingyu.music.update.RangeDownloadCheck',tmp],check=True,timeout=60)
updater=(p/'LabUpdater.java').read_text()
panel=(p/'LabUpdatePanel.java').read_text()
assert 'RangeApkDownload engine' in updater and 'cancelOnDismiss' not in updater
assert 'recordOutcome(a,failure)' in updater and 'p.failure(' in updater
assert 'next.packageName' in updater and 'signer.equals(cert(next))' in updater
assert 'applyStudioLightFrost(button' in panel and 's.bytesPerSecond' in panel
assert 'RangeApkDownload.validRange' not in updater # range boundary is transport
print('PASS: update lifecycle, persistent diagnostic UI and existing signature checks')
