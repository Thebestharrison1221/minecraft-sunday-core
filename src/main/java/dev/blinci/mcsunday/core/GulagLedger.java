package dev.blinci.mcsunday.core;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

public record GulagLedger(String runId, Map<UUID, Entry> entries) {
   public GulagLedger(String runId, Map<UUID, Entry> entries) {
      if (runId != null && !runId.isBlank()) {
         entries = Map.copyOf(entries);
         this.runId = runId;
         this.entries = entries;
      } else {
         throw new IllegalArgumentException("missing run ID");
      }
   }

   public static GulagLedger empty(String run) {
      return new GulagLedger(run, Map.of());
   }

   public Entry get(UUID player) {
      return (Entry)this.entries.get(player);
   }

   public GulagLedger queue(UUID id, PlayerRecord contestant, long now) {
      Objects.requireNonNull(id);
      if (contestant != null && id.equals(contestant.uuid()) && this.runId.equals(contestant.runId()) && contestant.participation() == Participation.ELIMINATED) {
         if (this.entries.containsKey(id)) {
            throw new IllegalStateException("Gulag attempt already exists; cannot requeue");
         } else {
            return this.with(id, GulagLedger.Status.QUEUED, now);
         }
      } else {
         throw new IllegalStateException("Contestant must be eliminated in the same run");
      }
   }

   public GulagLedger removeQueued(UUID id) {
      this.require(id, GulagLedger.Status.QUEUED);
      Map<UUID, Entry> changed = new HashMap(this.entries);
      changed.remove(id);
      return new GulagLedger(this.runId, changed);
   }

   public GulagLedger start(UUID id, long now) {
      this.require(id, GulagLedger.Status.QUEUED);
      return this.with(id, GulagLedger.Status.IN_ARENA, now);
   }

   public GulagLedger resolve(UUID id, boolean won, long now) {
      this.require(id, GulagLedger.Status.IN_ARENA);
      return this.with(id, won ? GulagLedger.Status.WON : GulagLedger.Status.LOST, now);
   }

   public boolean eligibleForManualRecovery(UUID id, PlayerRecord contestant) {
      Entry entry = (Entry)this.entries.get(id);
      return entry != null && entry.status() == GulagLedger.Status.WON && contestant != null && id.equals(contestant.uuid()) && this.runId.equals(contestant.runId()) && contestant.participation() == Participation.ELIMINATED;
   }

   private void require(UUID id, Status expected) {
      Entry entry = (Entry)this.entries.get(Objects.requireNonNull(id));
      if (entry == null || entry.status() != expected) {
         throw new IllegalStateException("Invalid Gulag transition: expected " + String.valueOf(expected));
      }
   }

   private GulagLedger with(UUID id, Status status, long now) {
      if (now < 0L) {
         throw new IllegalArgumentException("negative timestamp");
      } else {
         Map<UUID, Entry> changed = new HashMap(this.entries);
         changed.put(id, new Entry(status, now));
         return new GulagLedger(this.runId, changed);
      }
   }

   public static enum Status {
      QUEUED,
      IN_ARENA,
      WON,
      LOST;

   }

   public static record Entry(Status status, long updatedEpochSeconds) {
      public Entry {
         Objects.requireNonNull(status);
         if (updatedEpochSeconds < 0L) {
            throw new IllegalArgumentException("negative timestamp");
         }
      }
   }
}
