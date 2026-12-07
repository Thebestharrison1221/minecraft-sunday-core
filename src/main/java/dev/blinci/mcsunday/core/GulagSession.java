package dev.blinci.mcsunday.core;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

public record GulagSession(String runId, GulagMatchCoordinator coordinator, Map<String, Arena> arenas, Map<UUID, Score> scores, boolean closed) {
   public static final int HITS_TO_WIN = 3;
   public static final long HIT_COOLDOWN_MS = 750L;

   public GulagSession(String runId, GulagMatchCoordinator coordinator, Map<String, Arena> arenas, Map<UUID, Score> scores) {
      this(runId, coordinator, arenas, scores, false);
   }

   public GulagSession(String runId, GulagMatchCoordinator coordinator, Map<String, Arena> arenas, Map<UUID, Score> scores, boolean closed) {
      if (runId != null && !runId.isBlank() && coordinator != null && runId.equals(coordinator.attempts().runId()) && runId.equals(coordinator.matches().runId())) {
         arenas = Map.copyOf(arenas);
         scores = Map.copyOf(scores);

         for(Map.Entry<String, Arena> row : arenas.entrySet()) {
            requireName((String)row.getKey());
         }

         if (closed && coordinator.matches().activeCount() > 0) {
            throw new IllegalArgumentException("closed Gulag cannot have active matches");
         } else if (!scores.keySet().containsAll(coordinator.matches().matches().keySet())) {
            throw new IllegalArgumentException("missing match score");
         } else {
            for(Map.Entry<UUID, Score> row : scores.entrySet()) {
               GulagMatches.Match match = coordinator.matches().get((UUID)row.getKey());
               if (match == null) {
                  throw new IllegalArgumentException("orphan Gulag score");
               }

               Score score = (Score)row.getValue();
               if (match.active() && (score.aHits() >= 3 || score.bHits() >= 3)) {
                  throw new IllegalArgumentException("pending match has a winning score");
               }

               if (match.result() == GulagMatches.Result.A_WON && score.aHits() != 3) {
                  throw new IllegalArgumentException("winner A score mismatch");
               }

               if (match.result() == GulagMatches.Result.B_WON && score.bHits() != 3) {
                  throw new IllegalArgumentException("winner B score mismatch");
               }
            }

            this.runId = runId;
            this.coordinator = coordinator;
            this.arenas = arenas;
            this.scores = scores;
            this.closed = closed;
         }
      } else {
         throw new IllegalArgumentException("Gulag run mismatch");
      }
   }

   public static GulagSession empty(String runId) {
      return new GulagSession(runId, new GulagMatchCoordinator(GulagLedger.empty(runId), GulagMatches.empty(runId)), Map.of(), Map.of());
   }

   public GulagSession forRun(String nextRun) {
      return new GulagSession(nextRun, new GulagMatchCoordinator(GulagLedger.empty(nextRun), GulagMatches.empty(nextRun)), this.arenas, Map.of(), false);
   }

   public static String requireName(String arena) {
      if (arena != null && arena.matches("[a-zA-Z0-9_-]{1,40}")) {
         return arena;
      } else {
         throw new IllegalArgumentException("arena name: letters, digits, underscores, dashes (max 40)");
      }
   }

   public GulagSession setPoint(String arenaName, String slot, Position point) {
      requireName(arenaName);
      Objects.requireNonNull(point);
      if (this.coordinator.matches().matches().values().stream().anyMatch((m) -> m.active() && m.arena().equals(arenaName))) {
         throw new IllegalStateException("cannot edit arena during active match");
      } else {
         Arena old = (Arena)this.arenas.getOrDefault(arenaName, new Arena((Position)null, (Position)null, (Position)null));
         Arena var10000;
         switch (slot) {
            case "a" -> var10000 = new Arena(point, old.b(), old.exit());
            case "b" -> var10000 = new Arena(old.a(), point, old.exit());
            case "exit" -> var10000 = new Arena(old.a(), old.b(), point);
            default -> throw new IllegalArgumentException("invalid arena slot");
         }

         Arena changed = var10000;
         Map<String, Arena> next = new HashMap(this.arenas);
         next.put(arenaName, changed);
         return new GulagSession(this.runId, this.coordinator, next, this.scores, this.closed);
      }
   }

   public GulagSession queue(UUID player, PlayerRecord record, long now) {
      if (this.closed) {
         throw new IllegalStateException("Gulag is CLOSED");
      } else {
         return new GulagSession(this.runId, new GulagMatchCoordinator(this.coordinator.attempts().queue(player, record, now), this.coordinator.matches()), this.arenas, this.scores, this.closed);
      }
   }

   public GulagSession forgetQueued(UUID id) {
      GulagLedger.Entry entry = this.coordinator.attempts().get(id);
      if (entry != null && entry.status() == GulagLedger.Status.QUEUED) {
         GulagLedger nextAttempts = this.coordinator.attempts().removeQueued(id);
         return new GulagSession(this.runId, new GulagMatchCoordinator(nextAttempts, this.coordinator.matches()), this.arenas, this.scores, this.closed);
      } else {
         return this;
      }
   }

   public GulagSession begin(UUID id, UUID a, UUID b, String arena, long now) {
      if (this.closed) {
         throw new IllegalStateException("Gulag is CLOSED");
      } else {
         requireName(arena);
         Arena point = (Arena)this.arenas.get(arena);
         if (point != null && point.configured()) {
            GulagMatchCoordinator changed = this.coordinator.begin(id, a, b, arena, now);
            Map<UUID, Score> next = new HashMap(this.scores);
            next.put(id, GulagSession.Score.empty());
            return new GulagSession(this.runId, changed, this.arenas, next, this.closed);
         } else {
            throw new IllegalStateException("arena needs a, b and exit points");
         }
      }
   }

   public GulagSession voidMatch(UUID matchId, long now) {
      return new GulagSession(this.runId, this.coordinator.voidMatch(matchId, now), this.arenas, this.scores, this.closed);
   }

   public HitResult hit(UUID matchId, UUID attacker, UUID victim, long nowMillis, long nowSeconds) {
      if (this.closed) {
         throw new IllegalStateException("Gulag is CLOSED");
      } else {
         GulagMatches.Match match = this.coordinator.matches().get(matchId);
         if (match != null && match.active()) {
            if (!attacker.equals(victim) && match.contains(attacker) && match.contains(victim)) {
               Score old = (Score)this.scores.getOrDefault(matchId, GulagSession.Score.empty());
               boolean a = match.a().equals(attacker);
               long last = a ? old.lastA() : old.lastB();
               if (last > 0L && nowMillis - last < 750L) {
                  return new HitResult(this, false, false, (UUID)null, old.aHits(), old.bHits());
               } else {
                  Score nextScore = a ? new Score(old.aHits() + 1, old.bHits(), nowMillis, old.lastB()) : new Score(old.aHits(), old.bHits() + 1, old.lastA(), nowMillis);
                  boolean finished = a ? nextScore.aHits() >= 3 : nextScore.bHits() >= 3;
                  GulagMatchCoordinator nextCoordinator = finished ? this.coordinator.award(matchId, attacker, nowSeconds) : this.coordinator;
                  Map<UUID, Score> next = new HashMap(this.scores);
                  next.put(matchId, nextScore);
                  return new HitResult(new GulagSession(this.runId, nextCoordinator, this.arenas, next, this.closed), true, finished, finished ? attacker : null, nextScore.aHits(), nextScore.bHits());
               }
            } else {
               throw new IllegalArgumentException("hits must be between the two duelists");
            }
         } else {
            throw new IllegalStateException("not an active Gulag match");
         }
      }
   }

   public GulagSession forfeit(UUID matchId, UUID disconnected, long now) {
      GulagMatches.Match match = this.coordinator.matches().get(matchId);
      if (!this.closed && match != null && match.active() && match.contains(disconnected)) {
         UUID winner = disconnected.equals(match.a()) ? match.b() : match.a();
         Score before = (Score)this.scores.get(matchId);
         Score after = winner.equals(match.a()) ? new Score(3, before.bHits(), before.lastA(), before.lastB()) : new Score(before.aHits(), 3, before.lastA(), before.lastB());
         Map<UUID, Score> next = new HashMap(this.scores);
         next.put(matchId, after);
         return new GulagSession(this.runId, this.coordinator.award(matchId, winner, now), this.arenas, next, this.closed);
      } else {
         throw new IllegalStateException("No active match for disconnect forfeit");
      }
   }

   public GulagSession close(long now) {
      if (this.closed) {
         throw new IllegalStateException("Gulag already CLOSED");
      } else {
         GulagSession next = this;

         for(GulagMatches.Match match : this.coordinator.matches().matches().values()) {
            if (match.active()) {
               next = next.voidMatch(match.id(), now);
            }
         }

         return new GulagSession(this.runId, next.coordinator(), this.arenas, next.scores(), true);
      }
   }

   public GulagMatches.Match activeFor(UUID contestant) {
      for(GulagMatches.Match m : this.coordinator.matches().matches().values()) {
         if (m.active() && m.contains(contestant)) {
            return m;
         }
      }

      return null;
   }

   public GulagMatches.Match matchFor(UUID contestant) {
      for(GulagMatches.Match m : this.coordinator.matches().matches().values()) {
         if (m.contains(contestant)) {
            return m;
         }
      }

      return null;
   }

   public static record Position(String dimension, double x, double y, double z, float yaw, float pitch) {
      public Position(String dimension, double x, double y, double z, float yaw, float pitch) {
         if (dimension != null && dimension.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")) {
            if (Double.isFinite(x) && Double.isFinite(y) && Double.isFinite(z) && Float.isFinite(yaw) && Float.isFinite(pitch)) {
               if (!(y < (double)-10000.0F) && !(y > (double)10000.0F) && !(Math.abs(x) > (double)3.0E7F) && !(Math.abs(z) > (double)3.0E7F)) {
                  this.dimension = dimension;
                  this.x = x;
                  this.y = y;
                  this.z = z;
                  this.yaw = yaw;
                  this.pitch = pitch;
               } else {
                  throw new IllegalArgumentException("arena position out of bounds");
               }
            } else {
               throw new IllegalArgumentException("invalid arena position");
            }
         } else {
            throw new IllegalArgumentException("bad dimension ID");
         }
      }
   }

   public static record Arena(Position a, Position b, Position exit) {
      public boolean configured() {
         if (this.a != null && this.b != null && this.exit != null && this.a.dimension().equals(this.b.dimension())) {
            double dx = this.a.x() - this.b.x();
            double dy = this.a.y() - this.b.y();
            double dz = this.a.z() - this.b.z();
            return dx * dx + dy * dy + dz * dz >= (double)16.0F;
         } else {
            return false;
         }
      }
   }

   public static record Score(int aHits, int bHits, long lastA, long lastB) {
      public Score(int aHits, int bHits, long lastA, long lastB) {
         if (aHits >= 0 && bHits >= 0 && aHits <= 3 && bHits <= 3 && lastA >= 0L && lastB >= 0L && (aHits != 3 || bHits != 3)) {
            this.aHits = aHits;
            this.bHits = bHits;
            this.lastA = lastA;
            this.lastB = lastB;
         } else {
            throw new IllegalArgumentException("invalid Gulag score");
         }
      }

      public static Score empty() {
         return new Score(0, 0, 0L, 0L);
      }
   }

   public static record HitResult(GulagSession next, boolean accepted, boolean finished, UUID winner, int aHits, int bHits) {
   }
}
