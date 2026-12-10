package dev.blinci.mcsunday.core;

import static dev.blinci.mcsunday.core.Sim.check;
import static dev.blinci.mcsunday.core.Sim.same;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.LevelResource;

public class ResetGameTests {
   @GameTest(environment = "mcsunday_core_gametest:core")
   public void resetAfterFinishClearsTheRun(GameTestHelper helper) {
      MinecraftServer server = Sim.server(helper);
      ServerPlayer[] players = Sim.liveWith(server, "Romeo", "Sierra");
      DisconnectGameTests.killAndRespawn(server, players[1]);
      Sim.perform(EventEngine.Action.FINISH);

      same(1, Sim.command(server, "mscore reset confirm"), "reset result");
      EventState s = CoreApi.state();
      same(Phase.IDLE, s.phase(), "phase after reset");
      same("", s.runId(), "run after reset");
      same(0L, s.activeTicks(), "live time after reset");
      for (String name : new String[]{"Romeo", "Sierra"}) {
         same(Participation.UNASSIGNED, Sim.record(name).participation(), name + " after reset");
         same("", Sim.record(name).runId(), name + " run after reset");
      }
      same(1L, Sim.record("Sierra").deathCount(), "death count kept for audit");
      Sim.cleanSlate(server);
      helper.succeed();
   }

   @GameTest(environment = "mcsunday_core_gametest:core")
   public void resetIsRefusedWhileLiveOrPaused(GameTestHelper helper) {
      MinecraftServer server = Sim.server(helper);
      Sim.liveWith(server, "Tango");
      String run = CoreApi.state().runId();
      same(0, Sim.command(server, "mscore reset confirm"), "reset while LIVE");
      same(Phase.LIVE, CoreApi.state().phase(), "phase after refused reset");
      Sim.perform(EventEngine.Action.PAUSE);
      same(0, Sim.command(server, "mscore reset confirm"), "reset while PAUSED");
      same(run, CoreApi.state().runId(), "run kept");
      same(Participation.ALIVE, Sim.record("Tango").participation(), "roster kept");
      Sim.cleanSlate(server);
      helper.succeed();
   }

   @GameTest(environment = "mcsunday_core_gametest:core")
   public void resetNeedsConfirm(GameTestHelper helper) {
      MinecraftServer server = Sim.server(helper);
      Sim.cleanSlate(server);
      Sim.perform(EventEngine.Action.PREPARE);
      boolean refused;
      try {
         server.getCommands().getDispatcher().execute("mscore reset", server.createCommandSourceStack());
         refused = false;
      } catch (Exception e) {
         refused = true;
      }
      check(refused, "/mscore reset without confirm must not run");
      same(Phase.PREPARED, CoreApi.state().phase(), "phase after unconfirmed reset");
      Sim.cleanSlate(server);
      helper.succeed();
   }

   @GameTest(environment = "mcsunday_core_gametest:core")
   public void finishAndResetWaitForActiveGulagMatches(GameTestHelper helper) {
      MinecraftServer server = Sim.server(helper);
      ServerPlayer[] players = Sim.preparedWith(server, "Uniform", "Victor");
      GulagArena.setUp(helper, Sim.join(server, "StaffWhiskey"), "reset");
      Sim.perform(EventEngine.Action.START);
      ServerPlayer a = DisconnectGameTests.killAndRespawn(server, players[0]);
      ServerPlayer b = DisconnectGameTests.killAndRespawn(server, players[1]);
      UUID match;
      try {
         match = GulagRuntime.begin("reset", a, b);
      } catch (Exception e) {
         throw new AssertionError("could not begin duel", e);
      }
      same(0, Sim.command(server, "mscore finish"), "finish with an active match");
      same(Phase.LIVE, CoreApi.state().phase(), "phase kept");
      same(1, Sim.command(server, "msgulag void " + match), "void match");
      same(1, Sim.command(server, "mscore finish"), "finish after void");
      same(1, Sim.command(server, "mscore reset confirm"), "reset after void");
      Sim.cleanSlate(server);
      helper.succeed();
   }

   @GameTest(environment = "mcsunday_core_gametest:core")
   public void eliminatedPlayersArePlayableAgainAfterReset(GameTestHelper helper) {
      MinecraftServer server = Sim.server(helper);
      ServerPlayer[] players = Sim.liveWith(server, "Xray", "Yankee", "Zulu");
      ServerPlayer xray = DisconnectGameTests.killAndRespawn(server, players[0]);
      ServerPlayer yankee = DisconnectGameTests.killAndRespawn(server, players[1]);
      same(GameType.ADVENTURE, xray.gameMode.getGameModeForPlayer(), "online eliminated player in gallery");
      // yankee is offline when the reset happens
      Sim.leave(yankee);
      Sim.perform(EventEngine.Action.FINISH);
      Sim.perform(EventEngine.Action.RESET);

      same(GameType.SURVIVAL, xray.gameMode.getGameModeForPlayer(), "online eliminated player after reset");
      same(Level.OVERWORLD, xray.level().dimension(), "online eliminated player out of the gallery");
      // the test server forces creative on login, which release() leaves alone, so check the queue itself
      check(releaseQueue(server).contains(Sim.uuid("Yankee").toString()), "offline eliminated player queued for release");
      Sim.join(server, "Yankee");
      check(!releaseQueue(server).contains(Sim.uuid("Yankee").toString()), "release queue cleared on rejoin");
      Sim.cleanSlate(server);
      helper.succeed();
   }

   static String releaseQueue(MinecraftServer server) {
      try {
         Path file = server.getWorldPath(LevelResource.ROOT).resolve("data/minecraft_sunday/release-on-join.txt");
         return Files.exists(file) ? Files.readString(file) : "";
      } catch (IOException e) {
         throw new AssertionError("could not read the release queue", e);
      }
   }

   @GameTest(environment = "mcsunday_core_gametest:core")
   public void nextRunStartsClean(GameTestHelper helper) {
      MinecraftServer server = Sim.server(helper);
      ServerPlayer[] players = Sim.liveWith(server, "Alfa", "Bravo2");
      DisconnectGameTests.killAndRespawn(server, players[1]);
      String oldRun = CoreApi.state().runId();
      Sim.perform(EventEngine.Action.FINISH);
      Sim.perform(EventEngine.Action.RESET);
      Sim.perform(EventEngine.Action.PREPARE);

      String run = CoreApi.state().runId();
      check(!run.equals(oldRun), "new run id");
      same(Participation.UNASSIGNED, Sim.record("Bravo2").participation(), "old eliminated player in new run");
      same(run, Sim.record("Bravo2").runId(), "old eliminated player moved to new run");
      String gulag = GulagArena.overview();
      check(gulag.contains("matches=0") && gulag.contains("queued=0"), "fresh gulag: " + gulag);
      same(0L, CoreApi.state().activeTicks(), "live time reset");
      Sim.cleanSlate(server);
      helper.succeed();
   }

   // the countdown timer must not start a run that was reset while counting down
   @GameTest(environment = "mcsunday_core_gametest:countdown", maxTicks = 200)
   public void resetDuringCountdownCancelsIt(GameTestHelper helper) {
      MinecraftServer server = Sim.server(helper);
      Sim.cleanSlate(server);
      Sim.command(server, "mscore config countdownSeconds 3");
      Sim.command(server, "mscore config countdownUpgrade on");
      Sim.perform(EventEngine.Action.PREPARE);
      Sim.perform(EventEngine.Action.COUNTDOWN);
      helper.runAfterDelay(20, () -> Sim.guard(helper, () -> Sim.perform(EventEngine.Action.RESET)));
      helper.runAfterDelay(100, () -> Sim.guard(helper, () -> {
         same(Phase.IDLE, CoreApi.state().phase(), "phase after countdown would have ended");
         Sim.command(server, "mscore config countdownUpgrade off");
         Sim.command(server, "mscore config countdownSeconds 10");
         helper.succeed();
      }));
   }

   @GameTest(environment = "mcsunday_core_gametest:countdown_go", maxTicks = 200)
   public void countdownStartsTheRunAtZero(GameTestHelper helper) {
      MinecraftServer server = Sim.server(helper);
      Sim.cleanSlate(server);
      Sim.command(server, "mscore config countdownSeconds 3");
      Sim.command(server, "mscore config countdownUpgrade on");
      Sim.perform(EventEngine.Action.PREPARE);
      Sim.perform(EventEngine.Action.COUNTDOWN);
      helper.runAfterDelay(80, () -> Sim.guard(helper, () -> {
         same(Phase.LIVE, CoreApi.state().phase(), "phase after the countdown");
         Sim.command(server, "mscore config countdownUpgrade off");
         Sim.command(server, "mscore config countdownSeconds 10");
         Sim.cleanSlate(server);
         helper.succeed();
      }));
   }
}
