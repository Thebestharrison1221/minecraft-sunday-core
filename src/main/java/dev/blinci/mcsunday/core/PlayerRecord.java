package dev.blinci.mcsunday.core;

import java.util.Objects;
import java.util.UUID;

public record PlayerRecord(UUID uuid, String lastName, String runId, Participation participation, long joinCount, long deathCount, long lastSeenEpochSeconds) {
   public PlayerRecord {
      Objects.requireNonNull(uuid);
      Objects.requireNonNull(lastName);
      Objects.requireNonNull(runId);
      Objects.requireNonNull(participation);
      if (!lastName.isBlank() && lastName.length() <= 64) {
         if (joinCount >= 0L && deathCount >= 0L && lastSeenEpochSeconds >= 0L) {
            if (participation != Participation.UNASSIGNED && runId.isBlank()) {
               throw new IllegalArgumentException("Assigned player needs a run ID");
            }
         } else {
            throw new IllegalArgumentException("Invalid player counters");
         }
      } else {
         throw new IllegalArgumentException("Invalid player name");
      }
   }

   public PlayerRecord withParticipation(Participation newValue) {
      return new PlayerRecord(this.uuid, this.lastName, this.runId, newValue, this.joinCount, this.deathCount, this.lastSeenEpochSeconds);
   }
}
