package dev.blinci.mcsunday.core;

import java.util.Objects;
import java.util.UUID;

public record GulagMatchCoordinator(GulagLedger attempts, GulagMatches matches) {
   public GulagMatchCoordinator(GulagLedger attempts, GulagMatches matches) {
      Objects.requireNonNull(attempts);
      Objects.requireNonNull(matches);
      if (!attempts.runId().equals(matches.runId())) {
         throw new IllegalArgumentException("Gulag run IDs differ");
      } else {
         for(GulagMatches.Match match : matches.matches().values()) {
            GulagLedger.Entry a = attempts.get(match.a());
            GulagLedger.Entry b = attempts.get(match.b());
            if (a == null || b == null) {
               throw new IllegalStateException("Match refers to a missing attempt");
            }

            switch (match.result()) {
               case PENDING:
                  if (a.status() == GulagLedger.Status.IN_ARENA && b.status() == GulagLedger.Status.IN_ARENA) {
                     break;
                  }

                  throw new IllegalStateException("Pending match participants must be IN_ARENA");
               case A_WON:
                  if (a.status() == GulagLedger.Status.WON && b.status() == GulagLedger.Status.LOST) {
                     break;
                  }

                  throw new IllegalStateException("Inconsistent match winner");
               case B_WON:
                  if (a.status() == GulagLedger.Status.LOST && b.status() == GulagLedger.Status.WON) {
                     break;
                  }

                  throw new IllegalStateException("Inconsistent match winner");
               case VOID:
                  if (a.status() != GulagLedger.Status.IN_ARENA || b.status() != GulagLedger.Status.IN_ARENA) {
                     throw new IllegalStateException("Voided match needs manual reconciliation");
                  }
            }
         }

         this.attempts = attempts;
         this.matches = matches;
      }
   }

   public GulagMatchCoordinator begin(UUID matchId, UUID a, UUID b, String arena, long now) {
      GulagMatches newMatches = this.matches.create(matchId, a, b, arena, this.attempts, now);
      GulagLedger newAttempts = this.attempts.start(a, now).start(b, now);
      return new GulagMatchCoordinator(newAttempts, newMatches);
   }

   public GulagMatchCoordinator award(UUID matchId, UUID winner, long now) {
      Objects.requireNonNull(winner, "Winner required: voids require manual reconciliation");
      GulagMatches.Match match = this.matches.get(matchId);
      if (match != null && match.active() && match.contains(winner)) {
         UUID loser = winner.equals(match.a()) ? match.b() : match.a();
         GulagMatches newMatches = this.matches.resolve(matchId, winner, now);
         GulagLedger newAttempts = this.attempts.resolve(winner, true, now).resolve(loser, false, now);
         return new GulagMatchCoordinator(newAttempts, newMatches);
      } else {
         throw new IllegalStateException("No active match for this winner");
      }
   }

   public GulagMatchCoordinator voidMatch(UUID matchId, long now) {
      GulagMatches newMatches = this.matches.resolve(matchId, (UUID)null, now);
      return new GulagMatchCoordinator(this.attempts, newMatches);
   }
}
