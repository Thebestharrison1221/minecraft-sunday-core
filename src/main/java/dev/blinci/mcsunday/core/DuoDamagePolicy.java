package dev.blinci.mcsunday.core;

import java.util.Map;
import java.util.UUID;

public final class DuoDamagePolicy {
   private DuoDamagePolicy() {
   }

   public static boolean shouldCancel(String eventRunId, Phase phase, UUID attacker, UUID victim, Map<UUID, UUID> pairs, PlayerRecord attackerRecord, PlayerRecord victimRecord) {
      if (eventRunId != null && !eventRunId.isBlank() && phase != Phase.IDLE && phase != Phase.FINISHED && attacker != null && victim != null && !attacker.equals(victim) && pairs != null) {
         if (victim.equals(pairs.get(attacker)) && attacker.equals(pairs.get(victim))) {
            return eligible(eventRunId, attackerRecord) && eligible(eventRunId, victimRecord);
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   private static boolean eligible(String runId, PlayerRecord p) {
      return p != null && runId.equals(p.runId()) && p.participation() == Participation.ALIVE;
   }
}
