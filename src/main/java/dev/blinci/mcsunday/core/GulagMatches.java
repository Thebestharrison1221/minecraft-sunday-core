package dev.blinci.mcsunday.core;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

public record GulagMatches(String runId, Map<UUID, Match> matches) {
   public GulagMatches(String runId, Map<UUID, Match> matches) {
      if (runId != null && !runId.isBlank()) {
         matches = Map.copyOf(matches);
         Set<UUID> used = new HashSet();
         Set<String> arenas = new HashSet();

         for(Map.Entry<UUID, Match> saved : matches.entrySet()) {
            Match match = (Match)saved.getValue();
            if (!match.id().equals(saved.getKey())) {
               throw new IllegalArgumentException("mismatched match key");
            }

            if (!used.add(match.a()) || !used.add(match.b())) {
               throw new IllegalArgumentException("repeat Gulag entrant");
            }

            if (match.active() && !arenas.add(match.arena())) {
               throw new IllegalArgumentException("arena already active");
            }
         }

         this.runId = runId;
         this.matches = matches;
      } else {
         throw new IllegalArgumentException("missing run ID");
      }
   }

   public static GulagMatches empty(String runId) {
      return new GulagMatches(runId, Map.of());
   }

   public Match get(UUID matchId) {
      return (Match)this.matches.get(matchId);
   }

   public GulagMatches create(UUID id, UUID a, UUID b, String arena, GulagLedger attempts, long now) {
      Objects.requireNonNull(attempts);
      if (!this.runId.equals(attempts.runId())) {
         throw new IllegalStateException("run mismatch");
      } else if (attempts.get(a) != null && attempts.get(a).status() == GulagLedger.Status.QUEUED && attempts.get(b) != null && attempts.get(b).status() == GulagLedger.Status.QUEUED) {
         if (this.matches.containsKey(id)) {
            throw new IllegalStateException("duplicate match ID");
         } else {
            Map<UUID, Match> next = new HashMap(this.matches);
            next.put(id, new Match(id, a, b, arena, now, GulagMatches.Result.PENDING, 0L));
            return new GulagMatches(this.runId, next);
         }
      } else {
         throw new IllegalStateException("both contestants must be queued");
      }
   }

   public GulagMatches resolve(UUID matchId, UUID winner, long now) {
      Match match = (Match)this.matches.get(matchId);
      if (match != null && match.active()) {
         if (winner != null && !match.contains(winner)) {
            throw new IllegalArgumentException("winner not in match");
         } else {
            Result result = winner == null ? GulagMatches.Result.VOID : (winner.equals(match.a()) ? GulagMatches.Result.A_WON : GulagMatches.Result.B_WON);
            Map<UUID, Match> next = new HashMap(this.matches);
            next.put(matchId, new Match(match.id(), match.a(), match.b(), match.arena(), match.startedAt(), result, now));
            return new GulagMatches(this.runId, next);
         }
      } else {
         throw new IllegalStateException("match not pending");
      }
   }

   public int activeCount() {
      return (int)this.matches.values().stream().filter(Match::active).count();
   }

   public static enum Result {
      PENDING,
      A_WON,
      B_WON,
      VOID;

   }

   public static record Match(UUID id, UUID a, UUID b, String arena, long startedAt, Result result, long resolvedAt) {
      public Match(UUID id, UUID a, UUID b, String arena, long startedAt, Result result, long resolvedAt) {
         Objects.requireNonNull(id);
         Objects.requireNonNull(a);
         Objects.requireNonNull(b);
         Objects.requireNonNull(result);
         if (!a.equals(b) && arena != null && arena.matches("[a-zA-Z0-9_-]{1,40}") && startedAt >= 0L && resolvedAt >= 0L) {
            if ((result != GulagMatches.Result.PENDING || resolvedAt == 0L) && (result == GulagMatches.Result.PENDING || resolvedAt >= startedAt)) {
               this.id = id;
               this.a = a;
               this.b = b;
               this.arena = arena;
               this.startedAt = startedAt;
               this.result = result;
               this.resolvedAt = resolvedAt;
            } else {
               throw new IllegalArgumentException("Invalid resolution timestamp");
            }
         } else {
            throw new IllegalArgumentException("Invalid match parameters");
         }
      }

      public boolean contains(UUID contestant) {
         return this.a.equals(contestant) || this.b.equals(contestant);
      }

      public boolean active() {
         return this.result == GulagMatches.Result.PENDING;
      }
   }
}
