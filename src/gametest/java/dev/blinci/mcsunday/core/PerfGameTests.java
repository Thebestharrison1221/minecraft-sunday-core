package dev.blinci.mcsunday.core;

import static dev.blinci.mcsunday.core.Sim.check;
import static dev.blinci.mcsunday.core.Sim.same;

import java.io.IOException;
import java.nio.file.Path;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;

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

   // a wave of joins in one tick is written once, at the end of the tick, and does reach the disk
   @GameTest(environment = "mcsunday_core_gametest:saves", maxTicks = 100)
   public void joinsInOneTickAreSavedOnce(GameTestHelper helper) {
      MinecraftServer server = Sim.server(helper);
      Sim.cleanSlate(server);
      long saves = Perf.calls("save core state");
      for (int i = 0; i < 20; i++) {
         Sim.join(server, "Wave" + i);
      }
      same(saves, Perf.calls("save core state"), "saves during the joins");
      helper.runAfterDelay(2, () -> Sim.guard(helper, () -> {
         same(saves + 1, Perf.calls("save core state"), "saves after the tick");
         Path file = server.getWorldPath(LevelResource.ROOT).resolve("data/minecraft_sunday/core-state.properties");
         try {
            check(new EventStore(file).loadData().ledger().get(Sim.uuid("Wave19")) != null, "last joiner missing from the saved roster");
         } catch (IOException e) {
            throw new AssertionError(e);
         }
         Sim.cleanSlate(server);
         helper.succeed();
      }));
   }
}
