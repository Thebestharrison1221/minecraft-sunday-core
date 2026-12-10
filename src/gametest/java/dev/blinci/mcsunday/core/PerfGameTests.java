package dev.blinci.mcsunday.core;

import static dev.blinci.mcsunday.core.Sim.check;
import static dev.blinci.mcsunday.core.Sim.same;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

public class PerfGameTests {
   @GameTest(environment = "mcsunday_core_gametest:core")
   public void hooksAreTimed(GameTestHelper helper) {
      MinecraftServer server = Sim.server(helper);
      long joins = Perf.calls("join");
      long deaths = Perf.calls("death");
      long saves = Perf.calls("save core state");
      ServerPlayer[] p = Sim.liveWith(server, "Sierra");
      DisconnectGameTests.kill(p[0]);
      check(Perf.calls("join") > joins, "join not timed");
      check(Perf.calls("death") > deaths, "death not timed");
      check(Perf.calls("save core state") > saves, "core save not timed");
      check(Perf.calls("tick core") > 0, "tick not timed");
      String text = Perf.summary(server);
      check(text.startsWith("server mspt avg") && text.contains("death: "), "summary: " + text);
      same(1, Sim.command(server, "mscore perf"), "perf command");
      Sim.cleanSlate(server);
      helper.succeed();
   }
}
