package dev.blinci.mcsunday.core;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;

// writes everything staff need for a bug report into one local file. nothing is sent anywhere
final class BugReport {
   private static final int LOG_TAIL_BYTES = 128 * 1024;

   private BugReport() {
   }

   static void register() {
      CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> dispatcher.register(
         Commands.literal("mscore").requires(StaffLevels.VIEW)
            .then(Commands.literal("report")
               .executes(c -> write(c, ""))
               .then(Commands.argument("note", StringArgumentType.greedyString())
                  .executes(c -> write(c, StringArgumentType.getString(c, "note")))))));
   }

   private static int write(CommandContext<CommandSourceStack> c, String note) {
      MinecraftServer server = c.getSource().getServer();
      LocalDateTime now = LocalDateTime.now();
      Path file = server.getWorldPath(LevelResource.ROOT)
         .resolve("data/minecraft_sunday/reports/report-" + now.format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")) + ".txt");
      try {
         Files.createDirectories(file.getParent());
         Files.writeString(file, build(server, now, c.getSource().getTextName(), note));
      } catch (IOException | RuntimeException e) {
         MinecraftSundayCore.LOGGER.error("Could not write bug report", e);
         c.getSource().sendFailure(Component.literal("[MS Core] Could not write the report: " + e.getMessage()));
         return 0;
      }
      MinecraftSundayCore.LOGGER.info("Bug report written to {}", file);
      c.getSource().sendSuccess(() -> Component.literal("[MS Core] Report saved: " + server.getServerDirectory().relativize(file)), false);
      return 1;
   }

   static String build(MinecraftServer server, LocalDateTime now, String by, String note) {
      StringBuilder b = new StringBuilder();
      b.append("Minecraft Sunday Core report\n");
      b.append("written: ").append(now).append("\nby: ").append(by).append("\nnote: ").append(note.isBlank() ? "(none)" : note).append("\n\n");

      b.append("== event\n").append(RestartRecovery.check()).append('\n');
      try {
         EventState s = CoreApi.state();
         PlayerLedger roster = CoreRuntime.requirePlayers();
         b.append("revision=").append(s.revision()).append(" liveSeconds=").append(s.activeTicks() / 20L)
            .append(" knownPlayers=").append(roster.records().size())
            .append(" alive=").append(roster.count(Participation.ALIVE, s.runId()))
            .append(" eliminated=").append(roster.count(Participation.ELIMINATED, s.runId())).append('\n');
      } catch (RuntimeException e) {
         b.append("roster unavailable: ").append(e.getMessage()).append('\n');
      }
      b.append(Perf.summary(server)).append("\n\n");

      Runtime rt = Runtime.getRuntime();
      b.append("== server\n");
      b.append("minecraft ").append(server.getServerVersion()).append(", java ").append(System.getProperty("java.version"))
         .append(" (").append(System.getProperty("java.vm.name")).append("), ").append(System.getProperty("os.name")).append('\n');
      b.append("memory ").append((rt.totalMemory() - rt.freeMemory()) >> 20).append(" / ").append(rt.maxMemory() >> 20).append(" MB, ")
         .append(rt.availableProcessors()).append(" cpus\n");
      b.append("players ").append(server.getPlayerCount()).append('/').append(server.getMaxPlayers()).append(':');
      for (ServerPlayer p : server.getPlayerList().getPlayers()) {
         b.append(' ').append(p.getName().getString()).append('(').append(p.gameMode.getGameModeForPlayer().getName())
            .append(", ").append(p.level().dimension().identifier()).append(", ping ").append(p.connection.latency()).append(')');
      }
      b.append("\n\n== mods\n");
      FabricLoader.getInstance().getAllMods().stream()
         .filter(m -> m.getContainingMod().isEmpty())
         .sorted(Comparator.comparing(m -> m.getMetadata().getId()))
         .forEach(m -> b.append(m.getMetadata().getId()).append(' ').append(m.getMetadata().getVersion().getFriendlyString()).append('\n'));

      b.append("\n== end of logs/latest.log\n").append(logTail(server.getServerDirectory().resolve("logs/latest.log")));
      return b.toString();
   }

   private static String logTail(Path log) {
      if (!Files.exists(log)) {
         return "(no log file)\n";
      }
      try (RandomAccessFile f = new RandomAccessFile(log.toFile(), "r")) {
         long start = Math.max(0, f.length() - LOG_TAIL_BYTES);
         byte[] bytes = new byte[(int) (f.length() - start)];
         f.seek(start);
         f.readFully(bytes);
         String text = new String(bytes, StandardCharsets.UTF_8);
         // drop the partial first line
         return start == 0 ? text : text.substring(text.indexOf('\n') + 1);
      } catch (IOException e) {
         return "(could not read the log: " + e.getMessage() + ")\n";
      }
   }
}
