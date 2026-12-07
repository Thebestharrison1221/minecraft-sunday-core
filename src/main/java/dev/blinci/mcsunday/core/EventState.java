package dev.blinci.mcsunday.core;

import java.util.Objects;

public record EventState(int schema, Phase phase, String runId, long activeTicks, long revision) {
   public static final int SCHEMA = 1;

   public EventState {
      if (schema != 1) {
         throw new IllegalArgumentException("Unsupported state schema: " + schema);
      } else {
         Objects.requireNonNull(phase, "phase");
         Objects.requireNonNull(runId, "runId");
         if (activeTicks >= 0L && revision >= 0L) {
            if (phase != Phase.IDLE && runId.isBlank()) {
               throw new IllegalArgumentException("Missing run ID");
            }
         } else {
            throw new IllegalArgumentException("Negative counters");
         }
      }
   }

   public static EventState empty() {
      return new EventState(1, Phase.IDLE, "", 0L, 0L);
   }
}
