package dev.blinci.mcsunday.core;

import java.util.UUID;

public final class EventEngine {
   private EventState state;

   public EventEngine(EventState initialState) {
      this.state = initialState;
   }

   public synchronized EventState snapshot() {
      return this.state;
   }

   public synchronized void tick() {
      if (this.state.phase() == Phase.LIVE) {
         this.state = new EventState(1, this.state.phase(), this.state.runId(), Math.addExact(this.state.activeTicks(), 1L), this.state.revision());
      }

   }

   public synchronized Transition apply(Action action) {
      EventState old = this.state;
      switch (action.ordinal()) {
         case 0 -> require(old, Phase.IDLE, Phase.FINISHED);
         // from COUNTDOWN too, so a countdown cut off by a restart can be run again
         case 1 -> require(old, Phase.PREPARED, Phase.COUNTDOWN);
         case 2 -> require(old, Phase.PREPARED, Phase.COUNTDOWN);
         case 3 -> require(old, Phase.LIVE);
         case 4 -> require(old, Phase.PAUSED);
         case 5 -> require(old, Phase.LIVE, Phase.PAUSED);
         case 6 -> require(old, Phase.IDLE, Phase.PREPARED, Phase.COUNTDOWN, Phase.FINISHED);
         case 7 -> require(old, Phase.LIVE);
      }

      Phase var10000;
      switch (action.ordinal()) {
         case 0:
            var10000 = Phase.PREPARED;
            break;
         case 1:
            var10000 = Phase.COUNTDOWN;
            break;
         case 2:
         case 4:
            var10000 = Phase.LIVE;
            break;
         case 3:
         case 7:
            var10000 = Phase.PAUSED;
            break;
         case 5:
            var10000 = Phase.FINISHED;
            break;
         case 6:
            var10000 = Phase.IDLE;
            break;
         default:
            throw new MatchException((String)null, (Throwable)null);
      }

      Phase next = var10000;
      String runId = action == EventEngine.Action.PREPARE ? UUID.randomUUID().toString() : (action == EventEngine.Action.RESET ? "" : old.runId());
      long ticks = action != EventEngine.Action.PREPARE && action != EventEngine.Action.RESET ? old.activeTicks() : 0L;
      this.state = new EventState(1, next, runId, ticks, old.revision() + 1L);
      return new Transition(action, old, this.state);
   }

   private static Phase require(EventState state, Phase... allowed) {
      for(Phase phase : allowed) {
         if (phase == state.phase()) {
            return phase;
         }
      }

      throw new IllegalStateException("Cannot perform action from phase " + String.valueOf(state.phase()));
   }

   public static enum Action {
      PREPARE,
      COUNTDOWN,
      START,
      PAUSE,
      RESUME,
      FINISH,
      RESET,
      RECOVER;

   }

   public static record Transition(Action action, EventState before, EventState after) {
   }
}
