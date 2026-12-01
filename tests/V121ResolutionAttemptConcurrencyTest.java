import com.xingyu.music.data.ResolutionAttempt;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

/** Small JDK-only concurrency contract. Does not modify playback code. */
public class V121ResolutionAttemptConcurrencyTest {
  public static void main(String[] args) throws Exception {
    ResolutionAttempt a=new ResolutionAttempt();
    AtomicInteger learningWrites=new AtomicInteger();
    a.recordIfActive(learningWrites::incrementAndGet); // genuine pre-cancellation health update
    if(learningWrites.get()!=1) throw new AssertionError("pre-skip failure was suppressed");
    a.cancel();
    Thread late=new Thread(()->a.recordIfActive(learningWrites::incrementAndGet));
    late.start();late.join();
    if(learningWrites.get()!=1 || a.isActive()) throw new AssertionError("late learning write escaped cancellation");
    ResolutionAttempt other=new ResolutionAttempt();
    other.recordIfActive(learningWrites::incrementAndGet);
    if(learningWrites.get()!=2) throw new AssertionError("new track's learning was suppressed");
    // Cancellation and a write are serialized: when a learning callback owns the lock,
    // cancel() cannot return until it has finished, so nothing can write afterward.
    ResolutionAttempt c=new ResolutionAttempt();
    CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1),cancelled=new CountDownLatch(1);
    Thread writing=new Thread(()->c.recordIfActive(()->{
      entered.countDown();try{release.await();}catch(InterruptedException e){Thread.currentThread().interrupt();}
      learningWrites.incrementAndGet();
    }));
    writing.start();entered.await();
    Thread cancelling=new Thread(()->{c.cancel();cancelled.countDown();});
    cancelling.start();
    if(cancelled.getCount()!=1) throw new AssertionError("cancellation completed before protected write");
    release.countDown();writing.join();cancelling.join();
    int after=learningWrites.get();
    c.recordIfActive(learningWrites::incrementAndGet);
    if(learningWrites.get()!=after) throw new AssertionError("write after cancel completed");
    System.out.println("PASS V121 cancellation / true-failure accounting / stale-write fences");
  }
}
