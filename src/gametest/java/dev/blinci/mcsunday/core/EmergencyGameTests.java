package dev.blinci.mcsunday.core;

import static dev.blinci.mcsunday.core.Sim.check;
import static dev.blinci.mcsunday.core.Sim.same;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

public class EmergencyGameTests {
   static boolean hurt(ServerPlayer player) {
      float before = player.getHealth();
      player.hurtServer(player.level(), player.damageSources().generic(), 4.0F);
      return player.getHealth() < before;
   }

   @GameTest(environment = "mcsunday_core_gametest:core")
   public void emergencyPausesALiveRunAndBlocksDamageUntilResume(GameTestHelper helper) {
      MinecraftServer server = Sim.server(helper);
      ServerPlayer[] p = Sim.liveWith(server, "Echo");
      same(1, Sim.command(server, "mscore emergency"), "emergency result");
      same(Phase.PAUSED, CoreApi.state().phase(), "phase");
      check(EmergencyPause.active(), "emergency should be on");
      check(!hurt(p[0]), "player was hurt during the emergency pause");
      check(RestartRecovery.check().contains("EMERGENCY PAUSE ON"), "recovery check should show it");

      same(1, Sim.command(server, "mscore resume"), "resume result");
      same(Phase.LIVE, CoreApi.state().phase(), "phase after resume");
      check(!EmergencyPause.active(), "resume should end the emergency");
      check(hurt(p[0]), "player should be hurtable again after resume");
      Sim.cleanSlate(server);
      helper.succeed();
   }

   @GameTest(environment = "mcsunday_core_gametest:core")
   public void emergencyIsRefusedWithNothingRunning(GameTestHelper helper) {
      MinecraftServer server = Sim.server(helper);
      Sim.cleanSlate(server);
      same(0, Sim.command(server, "mscore emergency"), "emergency while idle");
      check(!EmergencyPause.active(), "emergency should stay off");
      helper.succeed();
   }

   @GameTest(environment = "mcsunday_core_gametest:emergency_countdown", maxTicks = 200)
   public void emergencyFreezesTheCountdown(GameTestHelper helper) {
      MinecraftServer server = Sim.server(helper);
      Sim.cleanSlate(server);
      Sim.command(server, "mscore config countdownSeconds 3");
      Sim.command(server, "mscore config countdownUpgrade on");
      Sim.perform(EventEngine.Action.PREPARE);
      Sim.perform(EventEngine.Action.COUNTDOWN);
      helper.runAfterDelay(20, () -> Sim.guard(helper, () -> same(1, Sim.command(server, "mscore emergency"), "emergency result")));
      helper.runAfterDelay(100, () -> Sim.guard(helper, () -> {
         same(Phase.COUNTDOWN, CoreApi.state().phase(), "phase after the countdown would have ended");
         check(EmergencyPause.active(), "emergency should still be on");
         same(1, Sim.command(server, "mscore start"), "start result");
         check(!EmergencyPause.active(), "start should end the emergency");
         Sim.command(server, "mscore config countdownUpgrade off");
         Sim.command(server, "mscore config countdownSeconds 10");
         Sim.cleanSlate(server);
         helper.succeed();
      }));
   }
}
