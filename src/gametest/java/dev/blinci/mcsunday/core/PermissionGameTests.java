package dev.blinci.mcsunday.core;

import com.mojang.brigadier.ParseResults;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.permissions.LevelBasedPermissionSet;
import net.minecraft.server.permissions.PermissionLevel;

// every command must parse at its level and be unknown one level below. nothing is executed
public class PermissionGameTests {
   private static final String[][] COMMANDS = {
      // players
      {"0", "msduo status"},
      {"0", "msduo invite Someone"},
      {"0", "msduo accept Someone"},
      {"0", "msduo decline"},
      // looking
      {"1", "mscore status"},
      {"1", "mscore diagnostics"},
      {"1", "mscore integrations"},
      {"1", "mscore players summary"},
      {"1", "mscore players get Someone"},
      {"1", "mscore recovery latest Someone"},
      {"1", "mscore recovery privacy"},
      {"1", "mscore recovery check"},
      {"1", "mscore report"},
      {"1", "mscore perf"},
      {"1", "mscore report the gulag broke"},
      {"1", "mscore config"},
      {"1", "msgulag status"},
      {"1", "msgulag inspect Someone"},
      {"1", "msgulag exits list"},
      {"1", "msgulag arena info main"},
      {"1", "msdirector status"},
      {"1", "msdirector list"},
      {"1", "msduo overview"},
      // running the event
      {"2", "mscore prepare"},
      {"2", "mscore countdown"},
      {"2", "mscore start"},
      {"2", "mscore pause"},
      {"2", "mscore resume"},
      {"2", "mscore finish"},
      {"2", "mscore emergency"},
      {"2", "mscore perf reset"},
      {"2", "mscore players enroll Someone"},
      {"2", "mscore players revive Someone confirm"},
      {"2", "mscore players release Someone confirm"},
      {"2", "mscore recovery snapshot Someone"},
      {"2", "mscore config countdownUpgrade on"},
      {"2", "mscore config countdownSeconds 10"},
      {"2", "msgulag spectate Someone"},
      {"2", "msgulag exits add"},
      {"2", "msgulag exits remove 1"},
      {"2", "msgulag arena set main a"},
      {"2", "msgulag queue Someone"},
      {"2", "msgulag begin main Someone Other"},
      {"2", "msgulag resume 00000000-0000-0000-0000-000000000000"},
      {"2", "msgulag void 00000000-0000-0000-0000-000000000000"},
      {"2", "msgulag return Someone"},
      {"2", "msdirector add cue 10 hello"},
      {"2", "msdirector action add cue 10 close_gulag"},
      {"2", "msdirector remove cue"},
      {"2", "msdirector skip cue"},
      {"2", "msdirector fire cue"},
      {"2", "msduo lock"},
      {"2", "msduo unlock"},
      {"2", "msduo autolock 60"},
      {"2", "msduo unpair Someone"},
      // can't be undone
      {"3", "mscore reset confirm"},
      {"3", "mscore recovery reload confirm"},
      {"3", "msgulag close"},
   };

   static boolean allowed(MinecraftServer server, String command, int level) {
      CommandSourceStack src = server.createCommandSourceStack().withPermission(LevelBasedPermissionSet.forLevel(PermissionLevel.byId(level)));
      ParseResults<CommandSourceStack> parse = server.getCommands().getDispatcher().parse(command, src);
      return !parse.getReader().canRead() && parse.getContext().getCommand() != null;
   }

   @GameTest(environment = "mcsunday_core_gametest:core")
   public void eachCommandNeedsItsLevel(GameTestHelper helper) {
      MinecraftServer server = Sim.server(helper);
      List<String> wrong = new ArrayList<>();
      for (String[] row : COMMANDS) {
         int level = Integer.parseInt(row[0]);
         if (!allowed(server, row[1], level)) {
            wrong.add("/" + row[1] + " refused at level " + level);
         }
         if (level > 0 && allowed(server, row[1], level - 1)) {
            wrong.add("/" + row[1] + " allowed at level " + (level - 1));
         }
      }
      Sim.check(wrong.isEmpty(), String.join("; ", wrong));
      helper.succeed();
   }
}
