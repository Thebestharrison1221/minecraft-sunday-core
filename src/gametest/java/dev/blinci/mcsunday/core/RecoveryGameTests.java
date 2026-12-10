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
import net.minecraft.world.level.storage.LevelResource;

// RestartRecovery.reloadAll runs the same load steps as a server start, so it stands in for a restart here.
// these break saved files on purpose, so they get their own batch
public class RecoveryGameTests {
   static Path data(MinecraftServer server, String file) {
      return server.getWorldPath(LevelResource.ROOT).resolve("data/minecraft_sunday/" + file);
   }

   static String read(Path file) {
      try {
         return Files.readString(file);
      } catch (IOException e) {
         throw new AssertionError("could not read " + file, e);
      }
   }

   static void write(Path file, String text) {
      try {
         Files.writeString(file, text);
      } catch (IOException e) {
         throw new AssertionError("could not write " + file, e);
      }
   }

   @GameTest(environment = "mcsunday_core_gametest:recovery")
   public void liveRunComesBackPausedWithRosterIntact(GameTestHelper helper) {
      MinecraftServer server = Sim.server(helper);
      ServerPlayer[] players = Sim.liveWith(server, "Papa", "Quebec");
      DisconnectGameTests.killAndRespawn(server, players[1]);
      String run = CoreApi.state().runId();

      RestartRecovery.reloadAll(server);
      same(Phase.PAUSED, CoreApi.state().phase(), "phase after restart");
      same(run, CoreApi.state().runId(), "run after restart");
      same(Participation.ALIVE, Sim.record("Papa").participation(), "alive player after restart");
      same(Participation.ELIMINATED, Sim.record("Quebec").participation(), "eliminated player after restart");
      check(CoreRuntime.startupNotice() != null && CoreRuntime.startupNotice().contains("resume"), "staff told to resume");
      check(RestartRecovery.check().contains("core=PAUSED"), "recovery check: " + RestartRecovery.check());

      same(1, Sim.command(server, "mscore resume"), "resume after restart");
      same(Phase.LIVE, CoreApi.state().phase(), "phase after resume");
      same(null, CoreRuntime.startupNotice(), "notice cleared once resumed");
      Sim.cleanSlate(server);
      helper.succeed();
   }

   @GameTest(environment = "mcsunday_core_gametest:recovery")
   public void interruptedCountdownCanBeRunAgain(GameTestHelper helper) {
      MinecraftServer server = Sim.server(helper);
      Sim.preparedWith(server, "Romeo2");
      Sim.perform(EventEngine.Action.COUNTDOWN);

      RestartRecovery.reloadAll(server);
      same(Phase.COUNTDOWN, CoreApi.state().phase(), "phase after restart");
      check(CoreRuntime.startupNotice() != null && CoreRuntime.startupNotice().contains("countdown"), "staff told about the countdown");
      same(1, Sim.command(server, "mscore countdown"), "countdown again");
      same(1, Sim.command(server, "mscore start"), "start");
      same(Phase.LIVE, CoreApi.state().phase(), "phase after start");
      Sim.cleanSlate(server);
      helper.succeed();
   }

   @GameTest(environment = "mcsunday_core_gametest:recovery")
   public void unreadableCoreStateCanBeFixedWithoutRestart(GameTestHelper helper) {
      MinecraftServer server = Sim.server(helper);
      Sim.cleanSlate(server);
      Sim.perform(EventEngine.Action.PREPARE);
      String run = CoreApi.state().runId();
      Path state = data(server, "core-state.properties");
      Path backup = data(server, "core-state.properties.bak");
      String good = read(state);
      write(state, "schema=9\n");
      write(backup, "schema=9\n");

      RestartRecovery.reloadAll(server);
      check(RestartRecovery.check().contains("core=NOT LOADED"), "recovery check: " + RestartRecovery.check());
      same(0, Sim.command(server, "mscore status"), "status while core is broken");
      // joining, dying and damage must keep working while the core is down
      ServerPlayer visitor = Sim.join(server, "Sierra2");
      DisconnectGameTests.killAndRespawn(server, visitor);

      write(state, good);
      same(1, Sim.command(server, "mscore recovery reload confirm"), "reload after the fix");
      same(Phase.PREPARED, CoreApi.state().phase(), "phase after reload");
      same(run, CoreApi.state().runId(), "run after reload");
      Sim.cleanSlate(server);
      helper.succeed();
   }

   @GameTest(environment = "mcsunday_core_gametest:recovery")
   public void unreadableGulagJournalCanBeFixedWithoutRestart(GameTestHelper helper) {
      MinecraftServer server = Sim.server(helper);
      ServerPlayer[] players = Sim.liveWith(server, "Tango2", "Uniform2");
      DisconnectGameTests.killAndRespawn(server, players[1]);
      Path journal = data(server, "gulag-session.properties");
      String good = read(journal);
      write(journal, "schema=9\n");

      RestartRecovery.reloadAll(server);
      check(GulagRuntime.health().contains("UNREADABLE"), "gulag health: " + GulagRuntime.health());
      same(0, Sim.command(server, "msgulag status"), "gulag status while broken");
      same(0, Sim.command(server, "mscore finish"), "finish is held while the journal is unreadable");

      write(journal, good);
      same(1, Sim.command(server, "mscore recovery reload confirm"), "reload after the fix");
      same("ok", GulagRuntime.health(), "gulag health after reload");
      same(1, Sim.command(server, "msgulag status"), "gulag status after reload");
      same(1, Sim.command(server, "mscore resume"), "resume");
      Sim.cleanSlate(server);
      helper.succeed();
   }

   @GameTest(environment = "mcsunday_core_gametest:recovery")
   public void reloadIsRefusedWhileLive(GameTestHelper helper) {
      MinecraftServer server = Sim.server(helper);
      Sim.liveWith(server, "Victor2");
      same(0, Sim.command(server, "mscore recovery reload confirm"), "reload while LIVE");
      same(Phase.LIVE, CoreApi.state().phase(), "still LIVE");
      Sim.cleanSlate(server);
      helper.succeed();
   }

   @GameTest(environment = "mcsunday_core_gametest:recovery")
   public void activeDuelSurvivesRestart(GameTestHelper helper) {
      MinecraftServer server = Sim.server(helper);
      ServerPlayer[] players = Sim.preparedWith(server, "Whiskey2", "Xray2");
      GulagArena.setUp(helper, Sim.join(server, "StaffYankee"), "restart");
      Sim.perform(EventEngine.Action.START);
      ServerPlayer a = DisconnectGameTests.killAndRespawn(server, players[0]);
      ServerPlayer b = DisconnectGameTests.killAndRespawn(server, players[1]);
      UUID match;
      try {
         match = GulagRuntime.begin("restart", a, b);
      } catch (Exception e) {
         throw new AssertionError("could not begin duel", e);
      }

      RestartRecovery.reloadAll(server);
      check(GulagRuntime.inActiveMatch(a.getUUID()), "duel still active after restart");
      same(1, Sim.command(server, "msgulag resume " + match), "staff can restage the duel");
      same(1, Sim.command(server, "msgulag void " + match), "void");
      Sim.cleanSlate(server);
      helper.succeed();
   }
}
