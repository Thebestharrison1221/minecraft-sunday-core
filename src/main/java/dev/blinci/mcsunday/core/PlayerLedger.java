package dev.blinci.mcsunday.core;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

public record PlayerLedger(Map<UUID, PlayerRecord> records) {
   public PlayerLedger(Map<UUID, PlayerRecord> records) {
      records = Map.copyOf(records);
      this.records = records;
   }

   public static PlayerLedger empty() {
      return new PlayerLedger(Map.of());
   }

   public PlayerRecord get(UUID uuid) {
      return (PlayerRecord)this.records.get(uuid);
   }

   public PlayerRecord findSaved(String identifier) {
      Objects.requireNonNull(identifier, "identifier");

      try {
         return (PlayerRecord)this.records.get(UUID.fromString(identifier));
      } catch (IllegalArgumentException var5) {
         PlayerRecord result = null;

         for(PlayerRecord player : this.records.values()) {
            if (player.lastName().equalsIgnoreCase(identifier)) {
               if (result != null) {
                  throw new IllegalArgumentException("Ambiguous saved player name; use UUID instead");
               }

               result = player;
            }
         }

         return result;
      }
   }

   public PlayerLedger onJoin(UUID id, String name, String run, long seen) {
      PlayerRecord old = (PlayerRecord)this.records.get(id);
      PlayerRecord next = old == null ? new PlayerRecord(id, name, run, Participation.UNASSIGNED, 1L, 0L, seen) : new PlayerRecord(id, name, run, old.runId().equals(run) ? old.participation() : Participation.UNASSIGNED, Math.addExact(old.joinCount(), 1L), old.deathCount(), seen);
      return this.with(next);
   }

   public PlayerLedger onLeave(UUID id, long seen) {
      PlayerRecord old = (PlayerRecord)this.records.get(id);
      return old == null ? this : this.with(new PlayerRecord(id, old.lastName(), old.runId(), old.participation(), old.joinCount(), old.deathCount(), seen));
   }

   public PlayerLedger enroll(UUID id, String run, Phase phase) {
      if (!run.isBlank() && phase != Phase.IDLE && phase != Phase.FINISHED) {
         PlayerRecord old = this.required(id);
         if (!old.runId().equals(run)) {
            throw new IllegalStateException("Player record belongs to another run");
         } else if (old.participation() == Participation.ELIMINATED) {
            throw new IllegalStateException("Eliminated player cannot be re-enrolled; revival isn't implemented");
         } else if (old.participation() == Participation.ALIVE) {
            throw new IllegalStateException("Player is already enrolled");
         } else {
            return this.with(old.withParticipation(Participation.ALIVE));
         }
      } else {
         throw new IllegalStateException("Prepare the run before enrolling contestants");
      }
   }

   public PlayerLedger onDeath(UUID id, String run, Phase phase, long seen) {
      if (phase != Phase.LIVE) {
         return this;
      } else {
         PlayerRecord old = (PlayerRecord)this.records.get(id);
         return old != null && old.runId().equals(run) && old.participation() == Participation.ALIVE ? this.with(new PlayerRecord(id, old.lastName(), old.runId(), Participation.ELIMINATED, old.joinCount(), Math.addExact(old.deathCount(), 1L), seen)) : this;
      }
   }

   public PlayerLedger revive(UUID id, String run, Phase phase) {
      if (!run.isBlank() && (phase == Phase.PREPARED || phase == Phase.PAUSED || phase == Phase.LIVE)) {
         PlayerRecord old = this.required(id);
         if (!old.runId().equals(run)) {
            throw new IllegalStateException("Wrong event run");
         } else if (old.participation() != Participation.ELIMINATED) {
            throw new IllegalStateException("Player is not eliminated");
         } else {
            return this.with(old.withParticipation(Participation.ALIVE));
         }
      } else {
         throw new IllegalStateException("Staff revive requires PREPARED, PAUSED or LIVE run");
      }
   }

   public PlayerLedger unassign(UUID id, String run, Phase phase) {
      if (!run.isBlank() && (phase == Phase.PREPARED || phase == Phase.PAUSED || phase == Phase.LIVE)) {
         PlayerRecord old = this.required(id);
         if (!old.runId().equals(run)) {
            throw new IllegalStateException("Wrong event run");
         } else if (old.participation() == Participation.UNASSIGNED) {
            throw new IllegalStateException("Player is already unassigned");
         } else {
            return this.with(old.withParticipation(Participation.UNASSIGNED));
         }
      } else {
         throw new IllegalStateException("Staff release requires an active event");
      }
   }

   public PlayerLedger reviveFromGulag(UUID id, String run, Phase phase, GulagLedger journal) {
      if (phase != Phase.LIVE && phase != Phase.PAUSED) {
         throw new IllegalStateException("Gulag recovery requires LIVE or PAUSED");
      } else {
         PlayerRecord old = this.required(id);
         if (journal != null && run.equals(journal.runId()) && journal.eligibleForManualRecovery(id, old)) {
            return this.with(old.withParticipation(Participation.ALIVE));
         } else {
            throw new IllegalStateException("No persisted Gulag victory for this eliminated contestant");
         }
      }
   }

   public PlayerLedger forRun(String run) {
      Map<UUID, PlayerRecord> next = new HashMap();

      for(PlayerRecord old : this.records.values()) {
         next.put(old.uuid(), new PlayerRecord(old.uuid(), old.lastName(), run, Participation.UNASSIGNED, old.joinCount(), old.deathCount(), old.lastSeenEpochSeconds()));
      }

      return new PlayerLedger(next);
   }

   public long count(Participation state, String run) {
      return this.records.values().stream().filter((p) -> p.runId().equals(run) && p.participation() == state).count();
   }

   private PlayerRecord required(UUID id) {
      return (PlayerRecord)Objects.requireNonNull((PlayerRecord)this.records.get(id), "Player has not joined this server yet");
   }

   private PlayerLedger with(PlayerRecord record) {
      Map<UUID, PlayerRecord> next = new HashMap(this.records);
      next.put(record.uuid(), record);
      return new PlayerLedger(next);
   }
}
