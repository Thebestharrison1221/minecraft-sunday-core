package dev.blinci.mcsunday.core;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.TreeMap;

public final class DirectorTimeline {
   private final TreeMap<String, Cue> cues = new TreeMap();
   private String runId = "";

   public DirectorTimeline() {
   }

   public DirectorTimeline(String runId, Collection<Cue> entries) {
      this.runId = (String)Objects.requireNonNull(runId);

      for(Cue cue : entries) {
         if (this.cues.putIfAbsent(cue.id(), cue) != null) {
            throw new IllegalArgumentException("Duplicate cue");
         }
      }

   }

   public String runId() {
      return this.runId;
   }

   public List<Cue> cues() {
      return List.copyOf(this.cues.values());
   }

   public DirectorTimeline withCue(Cue cue) {
      if (this.cues.containsKey(cue.id())) {
         throw new IllegalStateException("Cue already exists: " + cue.id());
      } else if (this.cues.size() >= 100) {
         throw new IllegalStateException("Maximum 100 cues");
      } else {
         DirectorTimeline copy = this.copy();
         copy.cues.put(cue.id(), cue);
         return copy;
      }
   }

   public DirectorTimeline remove(String id) {
      if (!this.cues.containsKey(id)) {
         throw new IllegalStateException("Unknown cue: " + id);
      } else {
         DirectorTimeline copy = this.copy();
         copy.cues.remove(id);
         return copy;
      }
   }

   public DirectorTimeline beginRun(String nextRun) {
      if (nextRun != null && !nextRun.isBlank()) {
         DirectorTimeline copy = new DirectorTimeline();
         copy.runId = nextRun;

         for(Cue cue : this.cues.values()) {
            copy.cues.put(cue.id(), cue.resetCopy());
         }

         return copy;
      } else {
         throw new IllegalArgumentException("Missing run ID");
      }
   }

   public DirectorTimeline reset() {
      DirectorTimeline copy = new DirectorTimeline();

      for(Cue cue : this.cues.values()) {
         copy.cues.put(cue.id(), cue.resetCopy());
      }

      return copy;
   }

   public List<Cue> due(String activeRun, long liveSeconds) {
      return this.runId.equals(activeRun) && !activeRun.isBlank() ? this.cues.values().stream().filter((c) -> c.pending() && c.atSecond() <= liveSeconds).sorted(Comparator.comparingLong(Cue::atSecond).thenComparing(Cue::id)).toList() : List.of();
   }

   public DirectorTimeline mark(String id, boolean skip) {
      Cue c = (Cue)this.cues.get(id);
      if (c != null && c.pending()) {
         DirectorTimeline copy = this.copy();
         copy.cues.put(id, skip ? c.skippedCopy() : c.firedCopy());
         return copy;
      } else {
         throw new IllegalStateException("Cue is missing or already resolved: " + id);
      }
   }

   private DirectorTimeline copy() {
      return new DirectorTimeline(this.runId, this.cues.values());
   }

   public static record Cue(String id, long atSecond, String message, boolean fired, boolean skipped) {
      public Cue {
         if (!id.matches("[a-z0-9_-]{1,32}")) {
            throw new IllegalArgumentException("Cue ID must be lowercase a-z, 0-9, _ or - (max 32)");
         } else if (atSecond >= 0L && atSecond <= 86400L) {
            if (message != null && !message.isBlank() && message.length() <= 240) {
               if (fired && skipped) {
                  throw new IllegalArgumentException("Cue cannot be both fired and skipped");
               }
            } else {
               throw new IllegalArgumentException("Cue text must be 1..240 characters");
            }
         } else {
            throw new IllegalArgumentException("Cue time out of range (0..86400 seconds)");
         }
      }

      public Cue firedCopy() {
         return new Cue(this.id, this.atSecond, this.message, true, false);
      }

      public Cue skippedCopy() {
         return new Cue(this.id, this.atSecond, this.message, false, true);
      }

      public Cue resetCopy() {
         return new Cue(this.id, this.atSecond, this.message, false, false);
      }

      public boolean pending() {
         return !this.fired && !this.skipped;
      }
   }
}
