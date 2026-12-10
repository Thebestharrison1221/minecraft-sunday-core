package dev.blinci.mcsunday.core;

import static dev.blinci.mcsunday.core.Sim.check;
import static dev.blinci.mcsunday.core.Sim.same;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;

public class ReportGameTests {
   @GameTest(environment = "mcsunday_core_gametest:core")
   public void reportIsWrittenWithStateModsAndNote(GameTestHelper helper) throws IOException {
      MinecraftServer server = Sim.server(helper);
      Sim.liveWith(server, "Romeo");
      Path dir = server.getWorldPath(LevelResource.ROOT).resolve("data/minecraft_sunday/reports");
      same(1, Sim.command(server, "mscore report gulag froze after a duel"), "report result");
      List<Path> files;
      try (Stream<Path> s = Files.list(dir)) {
         files = s.toList();
      }
      check(!files.isEmpty(), "no report file in " + dir);
      String text = Files.readString(files.getLast());
      for (String part : new String[]{"note: gulag froze after a duel", "core=LIVE", "alive=1", "Romeo(", "== mods", "mcsunday_core ", "== end of logs/latest.log"}) {
         check(text.contains(part), "report is missing \"" + part + "\"");
      }
      Sim.cleanSlate(server);
      helper.succeed();
   }
}
