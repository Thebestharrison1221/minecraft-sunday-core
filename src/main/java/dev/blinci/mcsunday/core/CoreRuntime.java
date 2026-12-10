package dev.blinci.mcsunday.core;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.storage.LevelResource;

public final class CoreRuntime {
   private static final List<Consumer<EventEngine.Transition>> LISTENERS = new ArrayList();
   private static EventEngine engine;
   private static EventStore store;
   private static PlayerLedger roster;
   private static long flushCounter;
   private static String startupNotice;
   // join/leave bookkeeping waiting for the end-of-tick save, so a wave of reconnects is one write instead of hundreds
   private static boolean rosterDirty;

   private CoreRuntime() {
   }

   static void addListener(Consumer<EventEngine.Transition> callback) {
      if (engine != null) {
         throw new IllegalStateException("Register integrations before startup");
      } else {
         LISTENERS.add((Consumer)Objects.requireNonNull(callback));
      }
   }

   static EventState requireState() {
      requireReady();
      return engine.snapshot();
   }

   static String startupNotice() {
      return startupNotice;
   }

   static PlayerLedger requirePlayers() {
      requireReady();
      return roster;
   }

   private static void requireReady() {
      if (engine == null || store == null || roster == null) {
         throw new IllegalStateException("Core isn't ready; check server logs");
      }
   }

   static void onServerStarted(MinecraftServer server) {
      Path stateFile = server.getWorldPath(LevelResource.ROOT).resolve("data/minecraft_sunday/core-state.properties");

      try {
         store = new EventStore(stateFile);
         CoreData loaded = store.loadData();
         engine = new EventEngine(loaded.state());
         roster = loaded.ledger();
         if (engine.snapshot().phase() == Phase.LIVE) {
            perform(EventEngine.Action.RECOVER);
            startupNotice = "The server restarted during a LIVE run, so it is PAUSED. Run /mscore resume once players are back.";
            MinecraftSundayCore.LOGGER.warn("Recovered LIVE run in PAUSED mode. Staff must /mscore resume.");
         } else if (engine.snapshot().phase() == Phase.COUNTDOWN) {
            startupNotice = "The server restarted during the countdown. Run /mscore countdown to count down again, or /mscore start.";
            MinecraftSundayCore.LOGGER.warn("Countdown was interrupted by the restart; staff must run it again or start");
         }

         MinecraftSundayCore.LOGGER.info("Minecraft Sunday Core ready: {} ({} known players)", engine.snapshot().phase(), roster.records().size());
      } catch (Exception ex) {
         engine = null;
         store = null;
         roster = null;
         MinecraftSundayCore.LOGGER.error("Core state failed to load; commands disabled to avoid data loss", ex);
      }

   }

   static void onServerTick() {
      if (engine != null && store != null && roster != null && engine.snapshot().phase() == Phase.LIVE) {
         engine.tick();
         if (++flushCounter >= 100L) {
            flushCounter = 0L;
            safeSave();
         }

      }
      if (rosterDirty && engine != null && store != null && roster != null) {
         safeSave();
      }
   }

   static void onServerStopping() {
      if (engine != null && store != null && roster != null) {
         safeSave();
      }

   }

   static void onServerStopped() {
      // staff reload calls this without a stop first
      if (rosterDirty && engine != null && store != null && roster != null) {
         safeSave();
      }
      rosterDirty = false;
      engine = null;
      store = null;
      roster = null;
      flushCounter = 0L;
      startupNotice = null;
   }

   static EventEngine.Transition perform(EventEngine.Action action) throws IOException {
      requireReady();
      EventState before = engine.snapshot();
      if ((action == EventEngine.Action.FINISH || action == EventEngine.Action.RESET) && GulagRuntime.hasPendingMatches()) {
         throw new IllegalStateException("Gulag matches are still open (/msgulag status, then /msgulag void), or the Gulag journal could not be read (/mscore recovery check)");
      } else {
         List<UUID> eliminated = action != EventEngine.Action.RESET ? List.of() : roster.records().values().stream()
            .filter((r) -> r.participation() == Participation.ELIMINATED && r.runId().equals(before.runId()))
            .map(PlayerRecord::uuid)
            .toList();
         EventEngine.Transition tx = engine.apply(action);
         if (action != EventEngine.Action.RECOVER) {
            startupNotice = null;
         }
         PlayerLedger changed = action != EventEngine.Action.PREPARE && action != EventEngine.Action.RESET ? roster : roster.forRun(tx.after().runId());

         try {
            store.save(new CoreData(tx.after(), changed));
         } catch (IOException e) {
            engine = new EventEngine(before);
            throw e;
         }

         roster = changed;
         rosterDirty = false;
         MinecraftSundayCore.LOGGER.info("Core {} -> {} ({})", new Object[]{before.phase(), tx.after().phase(), action});
         ResetRelease.afterReset(eliminated);

         for(Consumer<EventEngine.Transition> listener : List.copyOf(LISTENERS)) {
            try {
               listener.accept(tx);
            } catch (RuntimeException ex) {
               MinecraftSundayCore.LOGGER.error("Integration failed during {}", action, ex);
            }
         }

         return tx;
      }
   }

   static void onJoin(ServerPlayer player) {
      if (roster != null) {
         try {
            updatePlayersLater((ledger) -> ledger.onJoin(player.getUUID(), player.getName().getString(), engine.snapshot().runId(), Instant.now().getEpochSecond()));
         } catch (RuntimeException e) {
            MinecraftSundayCore.LOGGER.error("Could not record player join", e);
         }

         enforceEliminatedSpectator(player);
         ResetRelease.onJoin(player);
      }
   }

   static void onLeave(ServerPlayer player) {
      GulagRuntime.onPlayerLeave(player.getUUID());
      if (roster != null) {
         try {
            updatePlayersLater((ledger) -> ledger.onLeave(player.getUUID(), Instant.now().getEpochSecond()));
         } catch (RuntimeException e) {
            MinecraftSundayCore.LOGGER.error("Could not record player leave", e);
         }

      }
   }

   static void onDeath(ServerPlayer player) {
      if (roster != null) {
         try {
            PlayerLedger before = roster;
            updatePlayers((ledger) -> ledger.onDeath(player.getUUID(), engine.snapshot().runId(), engine.snapshot().phase(), Instant.now().getEpochSecond()));
            if (before != roster) {
               MinecraftSundayCore.LOGGER.info("Recorded elimination of {}", player.getName().getString());
               GulagRuntime.onEliminationRecorded(player);
            }
         } catch (RuntimeException | IOException e) {
            MinecraftSundayCore.LOGGER.error("Could not record player death", e);
         }

      }
   }

   static void onRespawn(ServerPlayer player) {
      enforceEliminatedSpectator(player);
   }

   private static void enforceEliminatedSpectator(ServerPlayer player) {
      if (roster != null && engine != null) {
         EventState state = engine.snapshot();
         if (state.phase() == Phase.LIVE || state.phase() == Phase.PAUSED) {
            PlayerRecord record = roster.get(player.getUUID());
            if (record != null && record.runId().equals(state.runId()) && record.participation() == Participation.ELIMINATED) {
               try {
                  GulagRuntime.onEliminatedPresence(player);
                  MinecraftSundayCore.LOGGER.info("Enforcing Gulag routing for eliminated player {}", player.getName().getString());
               } catch (RuntimeException ex) {
                  MinecraftSundayCore.LOGGER.error("Could not enforce spectator for eliminated player {}", player.getName().getString(), ex);
               }

            }
         }
      }
   }

   static PlayerRecord revive(ServerPlayer player) throws IOException {
      requireReady();
      if (GulagRuntime.inActiveMatch(player.getUUID())) {
         throw new IllegalStateException("Player is dueling; void the active Gulag match first");
      } else {
         GulagSession.Position landing = null;
         String landingIssue = null;

         try {
            landing = GulagRuntime.planStaffReturn(player);
         } catch (IllegalStateException ex) {
            landingIssue = ex.getMessage();
         }

         updatePlayers((ledger) -> ledger.revive(player.getUUID(), engine.snapshot().runId(), engine.snapshot().phase()));
         GulagRuntime.onStaffCorrected(player.getUUID());
         if (landing != null) {
            try {
               GulagRuntime.staffReturn(player, landing);
            } catch (RuntimeException ex) {
               player.setGameMode(GameType.SURVIVAL);
               player.setHealth(player.getMaxHealth());
               MinecraftSundayCore.LOGGER.warn("Staff correction: {} ALIVE but drop teleport failed; teleport to a safe Overworld spot manually", player.getName().getString(), ex);
            }
         } else {
            player.setGameMode(GameType.SURVIVAL);
            player.setHealth(player.getMaxHealth());
            MinecraftSundayCore.LOGGER.warn("Staff correction: {} restored ALIVE in place; no safe random drop ({}) — staff must teleport them manually", player.getName().getString(), landingIssue);
         }

         MinecraftSundayCore.LOGGER.warn("Staff correction: {} restored ALIVE; inventory not restored", player.getName().getString());
         return roster.get(player.getUUID());
      }
   }

   static PlayerRecord releaseStaff(ServerPlayer player) throws IOException {
      requireReady();
      if (GulagRuntime.inActiveMatch(player.getUUID())) {
         throw new IllegalStateException("Player is dueling; void the active Gulag match first");
      } else {
         updatePlayers((ledger) -> ledger.unassign(player.getUUID(), engine.snapshot().runId(), engine.snapshot().phase()));
         GulagRuntime.onStaffCorrected(player.getUUID());
         player.setGameMode(GameType.CREATIVE);
         MinecraftSundayCore.LOGGER.warn("Staff release: {} removed from event roster enforcement", player.getName().getString());
         return roster.get(player.getUUID());
      }
   }

   static PlayerRecord reviveFromGulag(ServerPlayer player, GulagLedger journal) throws IOException {
      requireReady();
      EventState state = engine.snapshot();
      if (state.phase() != Phase.LIVE && state.phase() != Phase.PAUSED) {
         throw new IllegalStateException("Gulag return requires LIVE or PAUSED");
      } else {
         updatePlayers((ledger) -> ledger.reviveFromGulag(player.getUUID(), state.runId(), state.phase(), journal));
         MinecraftSundayCore.LOGGER.info("Confirmed Gulag victory for {}, marked ALIVE (no inventory touched)", player.getName().getString());
         return roster.get(player.getUUID());
      }
   }

   static PlayerRecord enroll(ServerPlayer player) throws IOException {
      requireReady();
      if (!roster.records().containsKey(player.getUUID())) {
         onJoin(player);
      }

      updatePlayers((ledger) -> ledger.enroll(player.getUUID(), engine.snapshot().runId(), engine.snapshot().phase()));
      return roster.get(player.getUUID());
   }

   // for changes that don't decide who is still in: saved at the end of the tick (or by the next immediate save)
   private static void updatePlayersLater(UnaryOperator<PlayerLedger> operation) {
      requireReady();
      PlayerLedger changed = Objects.requireNonNull(operation.apply(roster));
      if (changed != roster && !changed.equals(roster)) {
         roster = changed;
         rosterDirty = true;
      }
   }

   private static void updatePlayers(UnaryOperator<PlayerLedger> operation) throws IOException {
      requireReady();
      PlayerLedger changed = (PlayerLedger)Objects.requireNonNull((PlayerLedger)operation.apply(roster));
      if (changed != roster && !changed.equals(roster)) {
         try {
            store.save(new CoreData(engine.snapshot(), changed));
         } catch (IOException var5) {
            if (engine.snapshot().phase() == Phase.LIVE) {
               try {
                  engine.apply(EventEngine.Action.PAUSE);
               } catch (IllegalStateException var4) {
               }

               MinecraftSundayCore.LOGGER.error("Roster persistence failed; LIVE run paused in memory", var5);
            }

            throw var5;
         }

         roster = changed;
         rosterDirty = false;
      }
   }

   private static void safeSave() {
      // one try per change: a failing disk is logged once and retried by the next save, not every tick
      rosterDirty = false;
      try {
         store.save(new CoreData(engine.snapshot(), roster));
      } catch (IOException ex) {
         MinecraftSundayCore.LOGGER.error("FATAL: core state save failed; pausing event in memory", ex);
         if (engine.snapshot().phase() == Phase.LIVE) {
            try {
               engine.apply(EventEngine.Action.PAUSE);
            } catch (IllegalStateException var2) {
            }
         }
      }

   }
}
