package dev.blinci.mcsunday.core;

import static dev.blinci.mcsunday.core.Sim.check;
import static dev.blinci.mcsunday.core.Sim.same;

import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

// a whole event with lots of fake players. only runs with `gradlew runGameTest -Pstress`, results go to the log
public class StressGameTests {
   private static final String[] TICK_HOOKS = {"tick core", "tick duo", "tick gulag", "tick director", "tick countdown"};
   // generous: the game test server shares the machine with gradle, the point is to catch something going quadratic
   private static final double MOD_MS_PER_TICK_BUDGET = 2.0;
   private static final double JOIN_MS_BUDGET = 25.0;
   private static final double DEATH_MS_BUDGET = 25.0;

   @GameTest(environment = "mcsunday_core_gametest:stress50", maxTicks = 2000)
   public void fiftyPlayers(GameTestHelper helper) {
      run(helper, 50);
   }

   @GameTest(environment = "mcsunday_core_gametest:stress200", maxTicks = 2000)
   public void twoHundredPlayers(GameTestHelper helper) {
      run(helper, 200);
   }

   static double ms(long nanos) {
      return nanos / 1e6;
   }

   static long tickNanos() {
      long sum = 0;
      for (String h : TICK_HOOKS) {
         sum += Perf.totalNanos(h);
      }
      return sum;
   }

   static void run(GameTestHelper helper, int n) {
      if (!Boolean.getBoolean("mcsunday.stress")) {
         helper.succeed();
         return;
      }
      MinecraftServer server = Sim.server(helper);
      List<String> out = new ArrayList<>();
      List<ServerPlayer> players = new ArrayList<>();
      String[] names = new String[n];
      for (int i = 0; i < n; i++) {
         names[i] = "S" + n + "x" + i;
      }

      Sim.cleanSlate(server);
      Sim.command(server, "mscore perf reset");
      Sim.perform(EventEngine.Action.PREPARE);
      long t = System.nanoTime();
      for (String name : names) {
         players.add(Sim.join(server, name));
      }
      double joinMs = ms(System.nanoTime() - t) / n;
      t = System.nanoTime();
      for (ServerPlayer p : players) {
         try {
            CoreRuntime.enroll(p);
         } catch (Exception e) {
            throw new AssertionError("enroll failed", e);
         }
      }
      out.add(String.format("join %.2f ms each, enroll %.2f ms each", joinMs, ms(System.nanoTime() - t) / n));
      Sim.perform(EventEngine.Action.START);
      long[] mark = {tickNanos(), Perf.calls("tick core")};

      helper.runAfterDelay(200, () -> Sim.guard(helper, () -> {
         double liveTick = ms(tickNanos() - mark[0]) / (Perf.calls("tick core") - mark[1]);
         out.add(String.format("live, %d alive: mod tick cost %.3f ms", n, liveTick));
         check(liveTick < MOD_MS_PER_TICK_BUDGET, "mod tick cost " + liveTick + " ms with everyone alive");

         long d = System.nanoTime();
         for (int i = 0; i < n / 2; i++) {
            players.set(i, DisconnectGameTests.killAndRespawn(server, players.get(i)));
         }
         double deathMs = ms(System.nanoTime() - d) / (n / 2);
         out.add(String.format("death + respawn %.2f ms each", deathMs));
         check(deathMs < DEATH_MS_BUDGET, "death took " + deathMs + " ms");
         PlayerLedger roster = CoreRuntime.requirePlayers();
         String run = CoreApi.state().runId();
         same((long) (n - n / 2), (long) roster.count(Participation.ALIVE, run), "alive after deaths");
         same((long) (n / 2), (long) roster.count(Participation.ELIMINATED, run), "eliminated after deaths");
         mark[0] = tickNanos();
         mark[1] = Perf.calls("tick core");
      }));

      helper.runAfterDelay(400, () -> Sim.guard(helper, () -> {
         double halfTick = ms(tickNanos() - mark[0]) / (Perf.calls("tick core") - mark[1]);
         out.add(String.format("live, %d eliminated in the gallery: mod tick cost %.3f ms", n / 2, halfTick));
         check(halfTick < MOD_MS_PER_TICK_BUDGET, "mod tick cost " + halfTick + " ms with half eliminated");

         // everyone drops and reconnects at once, like after a proxy hiccup
         long l = System.nanoTime();
         for (ServerPlayer p : players) {
            Sim.leave(p);
         }
         double leaveMs = ms(System.nanoTime() - l) / n;
         l = System.nanoTime();
         players.clear();
         for (String name : names) {
            players.add(Sim.join(server, name));
         }
         double rejoinMs = ms(System.nanoTime() - l) / n;
         out.add(String.format("leave %.2f ms each, rejoin %.2f ms each", leaveMs, rejoinMs));
         check(rejoinMs < JOIN_MS_BUDGET, "rejoin took " + rejoinMs + " ms");
         same(Participation.ELIMINATED, Sim.record(names[0]).participation(), "eliminated player after rejoin");
         same(Participation.ALIVE, Sim.record(names[n - 1]).participation(), "alive player after rejoin");
         same(2L, Sim.record(names[n - 1]).joinCount(), "join count after rejoin");
      }));

      helper.runAfterDelay(500, () -> Sim.guard(helper, () -> {
         int waiting = ResetRelease.pendingCount();
         long f = System.nanoTime();
         Sim.perform(EventEngine.Action.FINISH);
         Sim.perform(EventEngine.Action.RESET);
         out.add(String.format("finish + reset with %d players online: %.1f ms", n, ms(System.nanoTime() - f)));
         same(waiting, ResetRelease.pendingCount(), "players queued for release (all were online, so none should be)");
         out.add(Perf.summary(server));
         MinecraftSundayCore.LOGGER.info("STRESS {} players\n{}", n, String.join("\n", out));
         Sim.cleanSlate(server);
         helper.succeed();
      }));
   }
}
