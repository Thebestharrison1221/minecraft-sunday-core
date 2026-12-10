package dev.blinci.mcsunday.core;

import static dev.blinci.mcsunday.core.Sim.check;
import static dev.blinci.mcsunday.core.Sim.same;

import java.util.UUID;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;

public class DisconnectGameTests {
   static void kill(ServerPlayer player) {
      player.kill(player.level());
      check(player.isDeadOrDying(), player.getName().getString() + " did not die (mode " + player.gameMode.getGameModeForPlayer() + ", hp " + player.getHealth() + ")");
   }

   static ServerPlayer killAndRespawn(MinecraftServer server, ServerPlayer player) {
      kill(player);
      ServerPlayer respawned = server.getPlayerList().respawn(player, false, Entity.RemovalReason.KILLED);
      Sim.clientLoaded(respawned);
      return respawned;
   }

   @GameTest(environment = "mcsunday_core_gametest:core")
   public void aliveContestantKeepsStateAcrossReconnect(GameTestHelper helper) {
      MinecraftServer server = Sim.server(helper);
      ServerPlayer alpha = Sim.liveWith(server, "Alpha")[0];
      alpha.setGameMode(GameType.SURVIVAL);

      Sim.leave(alpha);
      same(Participation.ALIVE, Sim.record("Alpha").participation(), "state while offline");

      ServerPlayer back = Sim.join(server, "Alpha");
      PlayerRecord rec = Sim.record("Alpha");
      same(Participation.ALIVE, rec.participation(), "state after reconnect");
      same(CoreApi.state().runId(), rec.runId(), "run after reconnect");
      same(2L, rec.joinCount(), "join count");
      same(GameType.SURVIVAL, back.gameMode.getGameModeForPlayer(), "game mode after reconnect");
      Sim.cleanSlate(server);
      helper.succeed();
   }

   @GameTest(environment = "mcsunday_core_gametest:core")
   public void eliminatedContestantIsRoutedToGalleryOnReconnect(GameTestHelper helper) {
      MinecraftServer server = Sim.server(helper);
      ServerPlayer[] players = Sim.liveWith(server, "Bravo", "Charlie");
      ServerPlayer bravo = killAndRespawn(server, players[0]);
      same(Participation.ELIMINATED, Sim.record("Bravo").participation(), "state after death");

      Sim.leave(bravo);
      ServerPlayer back = Sim.join(server, "Bravo");
      same(Participation.ELIMINATED, Sim.record("Bravo").participation(), "state after reconnect");
      same(GameType.ADVENTURE, back.gameMode.getGameModeForPlayer(), "gallery game mode after reconnect");
      same(Level.END, back.level().dimension(), "gallery dimension after reconnect");
      Sim.cleanSlate(server);
      helper.succeed();
   }

   @GameTest(environment = "mcsunday_core_gametest:core")
   public void diedThenLeftStaysEliminated(GameTestHelper helper) {
      MinecraftServer server = Sim.server(helper);
      ServerPlayer delta = Sim.liveWith(server, "Delta", "Echo")[0];
      // dies and leaves on the death screen without respawning
      kill(delta);
      Sim.leave(delta);
      same(Participation.ELIMINATED, Sim.record("Delta").participation(), "state after dying then leaving");

      ServerPlayer back = Sim.join(server, "Delta");
      same(Participation.ELIMINATED, Sim.record("Delta").participation(), "state after reconnect");
      same(1L, Sim.record("Delta").deathCount(), "death counted once");
      if (back.isDeadOrDying()) {
         back = server.getPlayerList().respawn(back, false, Entity.RemovalReason.KILLED);
         Sim.clientLoaded(back);
      }
      same(GameType.ADVENTURE, back.gameMode.getGameModeForPlayer(), "gallery game mode after respawn");
      Sim.cleanSlate(server);
      helper.succeed();
   }

   @GameTest(environment = "mcsunday_core_gametest:core")
   public void reconnectWhilePausedKeepsState(GameTestHelper helper) {
      MinecraftServer server = Sim.server(helper);
      ServerPlayer[] players = Sim.liveWith(server, "Foxtrot", "Golf");
      ServerPlayer golf = killAndRespawn(server, players[1]);
      Sim.perform(EventEngine.Action.PAUSE);

      Sim.leave(players[0]);
      Sim.leave(golf);
      Sim.join(server, "Foxtrot");
      ServerPlayer golfBack = Sim.join(server, "Golf");
      same(Participation.ALIVE, Sim.record("Foxtrot").participation(), "alive player after paused reconnect");
      same(Participation.ELIMINATED, Sim.record("Golf").participation(), "eliminated player after paused reconnect");
      same(GameType.ADVENTURE, golfBack.gameMode.getGameModeForPlayer(), "eliminated player still in gallery while paused");
      Sim.cleanSlate(server);
      helper.succeed();
   }

   @GameTest(environment = "mcsunday_core_gametest:core")
   public void newPlayerJoiningMidEventIsNotEnrolled(GameTestHelper helper) {
      MinecraftServer server = Sim.server(helper);
      Sim.liveWith(server, "Hotel");
      ServerPlayer late = Sim.join(server, "India");
      same(Participation.UNASSIGNED, Sim.record("India").participation(), "late joiner");
      same(CoreApi.state().runId(), Sim.record("India").runId(), "late joiner run");
      check(late.gameMode.getGameModeForPlayer() != GameType.ADVENTURE, "late joiner must not be sent to the gallery");
      Sim.cleanSlate(server);
      helper.succeed();
   }

   @GameTest(environment = "mcsunday_core_gametest:core")
   public void renamedPlayerKeepsRecord(GameTestHelper helper) {
      MinecraftServer server = Sim.server(helper);
      Sim.liveWith(server, "Juliet");
      UUID id = Sim.uuid("Juliet");
      Sim.leave(server.getPlayerList().getPlayer(id));
      Sim.join(server, id, "JulietTwo");
      PlayerRecord rec = CoreRuntime.requirePlayers().get(id);
      same("JulietTwo", rec.lastName(), "name after rename");
      same(Participation.ALIVE, rec.participation(), "state after rename");
      Sim.cleanSlate(server);
      helper.succeed();
   }

   // the 20s reconnect grace runs on wall-clock time and the test server ticks unthrottled,
   // so the steps wait on real time (about 30s) rather than ticks
   @GameTest(environment = "mcsunday_core_gametest:gulag_grace", maxTicks = 5_000_000)
   public void gulagDuelistReconnectWithinGraceThenForfeitsAfterIt(GameTestHelper helper) {
      MinecraftServer server = Sim.server(helper);
      ServerPlayer[] players = Sim.preparedWith(server, "Kilo", "Lima");
      ServerPlayer staff = Sim.join(server, "StaffMike");
      GulagArena.setUp(helper, staff, "grace");
      Sim.perform(EventEngine.Action.START);
      ServerPlayer kilo = killAndRespawn(server, players[0]);
      ServerPlayer lima = killAndRespawn(server, players[1]);
      UUID match;
      try {
         match = GulagRuntime.begin("grace", kilo, lima);
      } catch (Exception e) {
         throw new AssertionError("could not begin duel", e);
      }

      Sim.leave(kilo);
      long start = System.currentTimeMillis();
      int[] step = {0};
      helper.onEachTick(() -> Sim.guard(helper, () -> {
         long waited = System.currentTimeMillis() - start;
         if (step[0] == 0 && waited >= 5_000) {
            // inside the grace window
            check(GulagRuntime.inActiveMatch(Sim.uuid("Kilo")), "match must survive a short disconnect");
            ServerPlayer back = Sim.join(server, "Kilo");
            same(GameType.ADVENTURE, back.gameMode.getGameModeForPlayer(), "duelist restaged on reconnect");
            check(back.distanceToSqr(GulagArena.a(helper)) < 4, "duelist back on their arena spawn");
            Sim.leave(back);
            step[0] = 1;
         } else if (step[0] == 1 && waited >= 5_000 + 26_000) {
            // grace (20s) plus room for the 4s check interval
            check(!GulagRuntime.inActiveMatch(Sim.uuid("Lima")), "match must end after the grace period");
            String kiloInfo = GulagArena.inspect("Kilo");
            check(kiloInfo.contains(match + " [B_WON]"), "disconnected fighter forfeits: " + kiloInfo);
            Sim.cleanSlate(server);
            step[0] = 2;
            helper.succeed();
         }
      }));
   }
}
