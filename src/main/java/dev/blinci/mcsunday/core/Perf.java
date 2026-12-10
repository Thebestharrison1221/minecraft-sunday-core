package dev.blinci.mcsunday.core;

import com.mojang.brigadier.context.CommandContext;
import java.util.LinkedHashMap;
import java.util.Map;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;

// how long the mod's own hooks take, next to the server's tick time. counts run from start-up or the last reset
final class Perf {
   // name -> {calls, total ns, max ns}. everything is called on the server thread
   private static final Map<String, long[]> HOOKS = new LinkedHashMap<>();

   private Perf() {
   }

   static void register() {
      CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> dispatcher.register(
         Commands.literal("mscore").requires(StaffLevels.VIEW)
            .then(Commands.literal("perf")
               .executes(Perf::show)
               .then(Commands.literal("reset").requires(StaffLevels.RUN).executes(c -> {
                  synchronized (Perf.class) {
                     HOOKS.clear();
                  }
                  c.getSource().sendSuccess(() -> Component.literal("[MS Core] Timings reset"), false);
                  return 1;
               })))));
   }

   static void time(String name, Runnable hook) {
      long start = System.nanoTime();
      try {
         hook.run();
      } finally {
         add(name, start);
      }
   }

   static synchronized void add(String name, long start) {
      long took = System.nanoTime() - start;
      long[] h = HOOKS.computeIfAbsent(name, k -> new long[3]);
      h[0]++;
      h[1] += took;
      h[2] = Math.max(h[2], took);
   }

   static synchronized long calls(String name) {
      long[] h = HOOKS.get(name);
      return h == null ? 0 : h[0];
   }

   static synchronized long totalNanos(String name) {
      long[] h = HOOKS.get(name);
      return h == null ? 0 : h[1];
   }

   static synchronized String summary(MinecraftServer server) {
      long[] ticks = server.getTickTimesNanos();
      long max = 0;
      for (long t : ticks) {
         max = Math.max(max, t);
      }
      StringBuilder b = new StringBuilder(String.format("server mspt avg %.2f, worst of last %d ticks %.2f",
         server.getAverageTickTimeNanos() / 1e6, ticks.length, max / 1e6));
      HOOKS.forEach((name, h) -> b.append(String.format("\n  %s: %d calls, avg %.3f ms, max %.2f ms, total %.0f ms",
         name, h[0], h[1] / 1e6 / h[0], h[2] / 1e6, h[1] / 1e6)));
      return b.toString();
   }

   private static int show(CommandContext<CommandSourceStack> c) {
      String text = summary(c.getSource().getServer());
      c.getSource().sendSuccess(() -> Component.literal("[MS Core] " + text), false);
      return 1;
   }
}
