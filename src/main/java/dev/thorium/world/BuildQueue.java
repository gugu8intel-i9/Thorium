package dev.thorium.world;

import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.util.Util;

/** The sections that changed since they were last built, and the order to build them in. */
final class BuildQueue {
   private static final boolean DISTANCE_ONLY = Boolean.getBoolean("thorium.distanceOnlyBuilds");
   private static final boolean NO_EARLY_BUILDS = Boolean.getBoolean("thorium.noEarlyBuilds");
   private static final int CAPACITY = BuilderThreads.COUNT * 24;
   private static final int MAX_CAPTURES_PER_FRAME = 96;
   private static final long REBUILD_INTERVAL_MS = 50L;
   private static final long BATCH_NANOS = 60_000_000L;
   private static final long SPREAD_NANOS = 400_000_000L;
   private static final int URGENT_SECTIONS = 3;
   private final SectionMap sections;
   private final Predicate<ThoriumSection> chunkLoaded;
   private final Predicate<ThoriumSection> neighborsLoaded;
   private final LongOpenHashSet dirty = new LongOpenHashSet();
   private final LongOpenHashSet waiting = new LongOpenHashSet();
   private int lastX = Integer.MIN_VALUE;
   private int lastZ = Integer.MIN_VALUE;
   private long lastBatch;
   private boolean editsPending;

   BuildQueue(SectionMap sections, Predicate<ThoriumSection> chunkLoaded, Predicate<ThoriumSection> neighborsLoaded) {
      this.sections = sections;
      this.chunkLoaded = chunkLoaded;
      this.neighborsLoaded = neighborsLoaded;
   }

   /** What to build now, most urgent first, and how many of them this frame has room for. */
   record Batch(List<ThoriumSection> sections, int limit) {
      static final Batch EMPTY = new Batch(List.of(), 0);
   }

   int ready() {
      return this.dirty.size();
   }

   /** Those still without the chunks around them. */
   int waiting() {
      return this.waiting.size();
   }

   void add(ThoriumSection section, boolean playerChanged) {
      this.editsPending |= playerChanged;
      this.waiting.remove(section.key);
      this.dirty.add(section.key);
   }

   void remove(long key) {
      this.dirty.remove(key);
      this.waiting.remove(key);
   }

   /** Looking through every waiting chunk costs time, so this gives a batch now and then, not every frame. */
   Batch next(View view, Collection<ThoriumSection> visible, int inFlight) {
      this.wake(view, visible);
      int capacity = CAPACITY - inFlight;
      long sinceBatch = System.nanoTime() - this.lastBatch;
      boolean due = capacity >= CAPACITY / 2 && sinceBatch >= BATCH_NANOS;
      if (!this.editsPending && !due || this.dirty.isEmpty()) {
         return Batch.EMPTY;
      }
      this.editsPending = false;
      this.lastBatch = System.nanoTime();
      List<ThoriumSection> found = this.candidates(view, inFlight < BuilderThreads.COUNT);
      return new Batch(found, limit(found, view, capacity, sinceBatch));
   }

   private void wake(View view, Collection<ThoriumSection> visible) {
      if ((view.x() != this.lastX || view.z() != this.lastZ) && !this.waiting.isEmpty()) {
         this.dirty.addAll(this.waiting);
         this.waiting.clear();
      }
      this.lastX = view.x();
      this.lastZ = view.z();
      for (ThoriumSection section : visible) {
         if (!section.built && this.waiting.remove(section.key)) {
            this.dirty.add(section.key);
         }
      }
   }

   private List<ThoriumSection> candidates(View view, boolean idle) {
      List<ThoriumSection> urgent = new ArrayList<>();
      List<ThoriumSection> offscreen = new ArrayList<>();
      long now = Util.getMillis();
      for (LongIterator keys = this.dirty.iterator(); keys.hasNext();) {
         ThoriumSection section = this.sections.get(keys.nextLong());
         if (section == null) {
            keys.remove();
         } else if (!this.buildable(section, view)) {
            keys.remove();
            this.waiting.add(section.key);
         } else if (section.playerDirty || !section.built || now - section.lastBuildMs >= REBUILD_INTERVAL_MS) {
            (section.playerDirty || !section.built || inView(section) ? urgent : offscreen).add(section);
         }
      }
      List<ThoriumSection> chosen = urgent.isEmpty() && idle ? offscreen : urgent;
      chosen.sort(
         Comparator.<ThoriumSection, Boolean>comparing(section -> !section.playerDirty)
            .thenComparing(section -> DISTANCE_ONLY || !inView(section))
            .thenComparingInt(view::distanceSqr)
      );
      return chosen;
   }

   private boolean buildable(ThoriumSection section, View view) {
      if (!view.inRange(section)) {
         return false;
      }
      return this.neighborsLoaded.test(section)
         || !DISTANCE_ONLY && !NO_EARLY_BUILDS && !section.built && inView(section) && view.insideFog(section) && this.chunkLoaded.test(section);
   }

   private static boolean inView(ThoriumSection section) {
      return DISTANCE_ONLY || section.seenStamp == SectionGraph.lastStamp();
   }

   /**
    * A row of chunks arrives while Minecraft is busy loading it. Building it all at once too makes that frame slow, so
    * far-off pieces are spread evenly over the next frames. Big backlogs still go at full speed.
    */
   private static int limit(List<ThoriumSection> found, View view, int capacity, long sinceBatch) {
      int limit = Math.min(capacity, MAX_CAPTURES_PER_FRAME);
      if (found.stream().anyMatch(section -> !section.built && view.distanceSqr(section) <= URGENT_SECTIONS * URGENT_SECTIONS)) {
         return limit;
      }
      return Math.min(limit, Math.max(2, (int)(found.size() * Math.min(sinceBatch, SPREAD_NANOS) / SPREAD_NANOS)));
   }
}
