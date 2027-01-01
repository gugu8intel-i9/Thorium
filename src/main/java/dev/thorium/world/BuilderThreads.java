package dev.thorium.world;

import dev.thorium.Thorium;
import dev.thorium.nativebridge.NativeCore;
import java.util.concurrent.PriorityBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/** Background threads for chunk work: what the player waits for first, then in the order given. */
final class BuilderThreads {
   static final int COUNT = Math.clamp(Runtime.getRuntime().availableProcessors() - 2L, 1, 8);
   private static final long CLOSE_SECONDS = 2L;
   private final AtomicInteger threads = new AtomicInteger();
   private final AtomicLong jobs = new AtomicLong();
   private final ThreadPoolExecutor executor = new ThreadPoolExecutor(
      COUNT, COUNT, 0L, TimeUnit.MILLISECONDS, new PriorityBlockingQueue<>(), this::thread
   );

   void run(boolean first, Runnable work) {
      this.executor.execute(new Job(first, this.jobs.getAndIncrement(), work));
   }

   void close() {
      this.executor.shutdownNow();
      try {
         if (!this.executor.awaitTermination(CLOSE_SECONDS, TimeUnit.SECONDS)) {
            Thorium.LOGGER.warn("Chunk builders are still busy after {} seconds", CLOSE_SECONDS);
         }
      } catch (InterruptedException e) {
         Thread.currentThread().interrupt();
      }
   }

   private Thread thread(Runnable work) {
      Thread thread = new Thread(() -> {
         NativeCore core = NativeCore.get();
         if (core != null) {
            core.backgroundThread();
         }
         work.run();
      }, "Thorium Chunk Builder " + this.threads.incrementAndGet());
      thread.setDaemon(true);
      thread.setPriority(Thread.NORM_PRIORITY - 1);
      return thread;
   }

   private record Job(boolean first, long number, Runnable work) implements Runnable, Comparable<Job> {
      @Override
      public void run() {
         this.work.run();
      }

      @Override
      public int compareTo(Job other) {
         return this.first == other.first ? Long.compare(this.number, other.number) : Boolean.compare(other.first, this.first);
      }
   }
}
