package dev.blinci.mcsunday.core;

import java.util.Objects;

public record CoreData(EventState state, PlayerLedger ledger) {
   public CoreData(EventState state, PlayerLedger ledger) {
      Objects.requireNonNull(state);
      Objects.requireNonNull(ledger);

      for(PlayerRecord record : ledger.records().values()) {
         if (!record.runId().equals(state.runId())) {
            throw new IllegalArgumentException("Player ledger run does not match core state for " + String.valueOf(record.uuid()));
         }
      }

      this.state = state;
      this.ledger = ledger;
   }

   public static CoreData empty() {
      return new CoreData(EventState.empty(), PlayerLedger.empty());
   }
}
