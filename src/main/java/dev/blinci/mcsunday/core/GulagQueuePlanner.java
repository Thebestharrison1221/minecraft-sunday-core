package dev.blinci.mcsunday.core;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class GulagQueuePlanner {
   public static final int DELAY_SECONDS = 15;

   private GulagQueuePlanner() {
   }

   public static Pair nextPair(GulagSession session, PlayerLedger roster, long nowEpoch, Set<UUID> onlineWithEmptyInventory) {
      if (!session.closed() && nowEpoch >= 0L) {
         List<Map.Entry<UUID, GulagLedger.Entry>> ready = session.coordinator().attempts().entries().entrySet().stream().filter((row) -> ((GulagLedger.Entry)row.getValue()).status() == GulagLedger.Status.QUEUED).filter((row) -> nowEpoch - ((GulagLedger.Entry)row.getValue()).updatedEpochSeconds() >= 15L).filter((row) -> onlineWithEmptyInventory.contains(row.getKey())).filter((row) -> {
            PlayerRecord rec = roster.get((UUID)row.getKey());
            return rec != null && rec.participation() == Participation.ELIMINATED && rec.runId().equals(session.runId());
         }).sorted(Comparator.comparingLong((Map.Entry<UUID, GulagLedger.Entry> row) -> row.getValue().updatedEpochSeconds()).thenComparing((row) -> ((UUID)row.getKey()).toString())).limit(2L).toList();
         return ready.size() == 2 ? new Pair((UUID)((Map.Entry)ready.get(0)).getKey(), (UUID)((Map.Entry)ready.get(1)).getKey()) : null;
      } else {
         return null;
      }
   }

   public static record Pair(UUID a, UUID b) {
   }
}
