package dev.blinci.mcsunday.core;

import java.io.IOException;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;

public final class DirectorRuntime {
   private static DirectorStore store;
   private static DirectorTimeline timeline;
   private static MinecraftServer server;
   private static long lastCheckedSecond = -1L;

   private DirectorRuntime() {
   }

   static void onStarted(MinecraftServer srv) {
      server = srv;
      store = new DirectorStore(srv.getWorldPath(LevelResource.ROOT).resolve("data/minecraft_sunday/event-director.properties"));

      try {
         timeline = store.load();
         EventState state = CoreApi.state();
         if (!state.runId().isBlank() && !state.runId().equals(timeline.runId())) {
            timeline = timeline.beginRun(state.runId());
            store.save(timeline);
         }

         MinecraftSundayCore.LOGGER.info("MS Event Director ready: {} cues", timeline.cues().size());
      } catch (Exception e) {
         timeline = null;
         MinecraftSundayCore.LOGGER.error("Director disabled: invalid or inaccessible saved schedule", e);
      }

   }

   static void onStopped() {
      store = null;
      timeline = null;
      server = null;
      lastCheckedSecond = -1L;
   }

   static void onTick() {
      if (timeline != null && server != null) {
         EventState state = CoreApi.state();
         if (state.phase() == Phase.LIVE && timeline.runId().equals(state.runId())) {
            long sec = state.activeTicks() / 20L;
            if (sec != lastCheckedSecond) {
               lastCheckedSecond = sec;

               for(DirectorTimeline.Cue c : timeline.due(state.runId(), sec)) {
                  try {
                     if (DirectorAction.isAction(c.message())) {
                        apply(DirectorAction.decode(c.message()));
                        mutate(timeline.mark(c.id(), false));
                        MinecraftSundayCore.LOGGER.info("Director applied {} at {}s", c.id(), sec);
                     } else {
                        mutate(timeline.mark(c.id(), false));
                        announce(c);
                     }
                  } catch (Exception e) {
                     MinecraftSundayCore.LOGGER.error("Director cue {} not completed; staff must inspect", c.id(), e);
                     return;
                  }
               }

            }
         }
      }
   }

   static void onTransition(EventEngine.Transition tx) {
      if (timeline != null && store != null) {
         try {
            if (tx.action() == EventEngine.Action.PREPARE) {
               mutate(timeline.beginRun(tx.after().runId()));
            }

            if (tx.action() == EventEngine.Action.RESET) {
               mutate(timeline.reset());
            }

            lastCheckedSecond = -1L;
         } catch (IOException e) {
            MinecraftSundayCore.LOGGER.error("Director failed to persist transition; disabled", e);
            timeline = null;
         }

      }
   }

   static String health() {
      return timeline == null ? "DISABLED (schedule unreadable or a save failed)" : "ok, " + timeline.cues().size() + " cues";
   }

   static DirectorTimeline snapshot() {
      if (timeline == null) {
         throw new IllegalStateException("Director disabled; inspect server logs");
      } else {
         return timeline;
      }
   }

   static void add(String id, long second, String message) throws IOException {
      if (DirectorAction.isAction(message)) {
         throw new IllegalArgumentException("Reserved action prefix; use /msdirector action add");
      } else {
         mutate(snapshot().withCue(new DirectorTimeline.Cue(id, second, message, false, false)));
      }
   }

   static void addAction(String id, long second, String action) throws IOException {
      mutate(snapshot().withCue(new DirectorTimeline.Cue(id, second, DirectorAction.parse(action).encode(), false, false)));
   }

   private static void apply(DirectorAction action) throws IOException {
      EventState state = CoreApi.state();
      if (state.phase() != Phase.LIVE) {
         throw new IllegalStateException("Actions require LIVE (currently " + String.valueOf(state.phase()) + ")");
      } else {
         switch (action) {
            case DUO_LOCK -> DuoRuntime.setLocked(true);
            case DUO_UNLOCK -> DuoRuntime.setLocked(false);
         }

      }
   }

   static void remove(String id) throws IOException {
      mutate(snapshot().remove(id));
   }

   static void skip(String id) throws IOException {
      mutate(snapshot().mark(id, true));
   }

   static void fire(String id) throws IOException {
      DirectorTimeline.Cue cue = (DirectorTimeline.Cue)snapshot().cues().stream().filter((c) -> c.id().equals(id)).findFirst().orElseThrow(() -> new IllegalStateException("Unknown cue"));
      if (DirectorAction.isAction(cue.message())) {
         apply(DirectorAction.decode(cue.message()));
         mutate(snapshot().mark(id, false));
      } else {
         mutate(snapshot().mark(id, false));
         announce(cue);
      }

   }

   private static void mutate(DirectorTimeline updated) throws IOException {
      if (store == null) {
         throw new IllegalStateException("Director not ready");
      } else {
         store.save(updated);
         timeline = updated;
      }
   }

   private static void announce(DirectorTimeline.Cue cue) {
      if (server != null) {
         Component message = Component.literal("[S.U.N.D.A.Y.] " + cue.message());
         server.getPlayerList().broadcastSystemMessage(message, false);
         MinecraftSundayCore.LOGGER.info("Event Director fired {} at {}s: {}", new Object[]{cue.id(), cue.atSecond(), cue.message()});
      }
   }
}
