package dev.blinci.mcsunday.core;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import java.util.Optional;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

public final class CoreCommands {
   private CoreCommands() {
   }

   static void register() {
      CommandRegistrationCallback.EVENT.register((CommandRegistrationCallback)(dispatcher, registryAccess, environment) -> dispatcher.register((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)Commands.literal("mscore").requires(StaffLevels.VIEW)).then(Commands.literal("status").executes(CoreCommands::status))).then(Commands.literal("integrations").executes(CoreCommands::integrations))).then(Commands.literal("diagnostics").executes(CoreCommands::diagnostics))).then(((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)Commands.literal("players").then(Commands.literal("summary").executes(CoreCommands::summary))).then(Commands.literal("get").then(Commands.argument("target", StringArgumentType.word()).executes(CoreCommands::playerGet)))).then(Commands.literal("enroll").requires(StaffLevels.RUN).then(Commands.argument("target", EntityArgument.player()).executes(CoreCommands::playerEnroll)))).then(Commands.literal("revive").requires(StaffLevels.RUN).then(Commands.argument("target", EntityArgument.player()).then(Commands.literal("confirm").executes(CoreCommands::playerRevive))))).then(Commands.literal("release").requires(StaffLevels.RUN).then(Commands.argument("target", EntityArgument.player()).then(Commands.literal("confirm").executes(CoreCommands::playerRelease)))))).then(((LiteralArgumentBuilder)((LiteralArgumentBuilder)Commands.literal("recovery").then(Commands.literal("snapshot").requires(StaffLevels.RUN).then(Commands.argument("target", EntityArgument.player()).executes(CoreCommands::snapshot)))).then(Commands.literal("latest").then(Commands.argument("target", StringArgumentType.word()).executes(CoreCommands::latest)))).then(Commands.literal("privacy").executes((c) -> ok(c, "Playerdata snapshots are local, staff-triggered, and include WHOLE saved player profiles. No HTTP, chat or audio recording. Offline restore only; duplicates are possible."))))).then(Commands.literal("prepare").requires(StaffLevels.RUN).executes((c) -> transition(c, EventEngine.Action.PREPARE)))).then(Commands.literal("countdown").requires(StaffLevels.RUN).executes((c) -> transition(c, EventEngine.Action.COUNTDOWN)))).then(Commands.literal("start").requires(StaffLevels.RUN).executes((c) -> transition(c, EventEngine.Action.START)))).then(Commands.literal("pause").requires(StaffLevels.RUN).executes((c) -> transition(c, EventEngine.Action.PAUSE)))).then(Commands.literal("resume").requires(StaffLevels.RUN).executes((c) -> transition(c, EventEngine.Action.RESUME)))).then(Commands.literal("finish").requires(StaffLevels.RUN).executes((c) -> transition(c, EventEngine.Action.FINISH)))).then(Commands.literal("reset").requires(StaffLevels.ADMIN).then(Commands.literal("confirm").executes((c) -> transition(c, EventEngine.Action.RESET))))));
   }

   private static int status(CommandContext<CommandSourceStack> c) {
      try {
         EventState s = CoreApi.state();
         String var10001 = String.valueOf(s.phase());
         return ok(c, "Phase=" + var10001 + " | Run=" + s.runId() + " | Live time=" + s.activeTicks() / 20L + "s | Revision=" + s.revision());
      } catch (RuntimeException e) {
         return fail(c, e.getMessage());
      }
   }

   private static int integrations(CommandContext<CommandSourceStack> c) {
      String[] optional = new String[]{"stitch", "overseer", "amp", "etch", "foundry", "mirror", "kinetic", "handyman", "hyperspace", "chatterbox", "nexus", "toolbox", "voicechat", "vox", "mcsunday_recorder"};
      StringBuilder b = new StringBuilder("Installed IDs (presence only): ");

      for(String id : optional) {
         b.append(id).append('=').append(FabricLoader.getInstance().isModLoaded(id) ? "yes" : "no").append("; ");
      }

      return ok(c, b.toString());
   }

   private static int diagnostics(CommandContext<CommandSourceStack> c) {
      try {
         EventState s = CoreApi.state();
         PlayerLedger roster = CoreRuntime.requirePlayers();
         boolean recorder = FabricLoader.getInstance().isModLoaded("mcsunday_recorder");
         String var10001 = String.valueOf(s.phase());
         return ok(c, "phase=" + var10001 + " | run=" + s.runId() + " | revision=" + s.revision() + " | liveSeconds=" + s.activeTicks() / 20L + " | knownPlayers=" + roster.records().size() + " | alive=" + roster.count(Participation.ALIVE, s.runId()) + " | eliminated=" + roster.count(Participation.ELIMINATED, s.runId()) + " | recorderInstalled=" + recorder + " (presence only; not recording status)");
      } catch (RuntimeException ex) {
         return fail(c, ex.getMessage());
      }
   }

   private static int summary(CommandContext<CommandSourceStack> c) {
      try {
         PlayerLedger p = CoreRuntime.requirePlayers();
         String run = CoreApi.state().runId();
         int var10001 = p.records().size();
         return ok(c, "Tracked=" + var10001 + " | Waiting=" + p.count(Participation.UNASSIGNED, run) + " | Alive=" + p.count(Participation.ALIVE, run) + " | Eliminated=" + p.count(Participation.ELIMINATED, run));
      } catch (RuntimeException e) {
         return fail(c, e.getMessage());
      }
   }

   private static int playerGet(CommandContext<CommandSourceStack> c) {
      try {
         String target = StringArgumentType.getString(c, "target");
         PlayerRecord p = CoreRuntime.requirePlayers().findSaved(target);
         if (p == null) {
            return fail(c, "No saved record for " + target);
         } else {
            String var10001 = p.lastName();
            return ok(c, var10001 + " [" + String.valueOf(p.uuid()) + "] state=" + String.valueOf(p.participation()) + " | joins=" + p.joinCount() + " | eliminations=" + p.deathCount());
         }
      } catch (Exception e) {
         return fail(c, e.getMessage());
      }
   }

   private static int playerEnroll(CommandContext<CommandSourceStack> c) {
      try {
         ServerPlayer target = EntityArgument.getPlayer(c, "target");
         PlayerRecord p = CoreRuntime.enroll(target);
         String var10001 = p.lastName();
         return ok(c, var10001 + " enrolled as ALIVE in run " + p.runId());
      } catch (Exception e) {
         return fail(c, "No change: " + e.getMessage());
      }
   }

   private static int playerRevive(CommandContext<CommandSourceStack> c) {
      try {
         ServerPlayer target = EntityArgument.getPlayer(c, "target");
         PlayerRecord p = CoreRuntime.revive(target);
         return ok(c, p.lastName() + " corrected ALIVE in SURVIVAL; safe random return attempted. If not in Overworld, staff must teleport manually. Inventory NOT restored; death count kept for audit.");
      } catch (Exception e) {
         return fail(c, "Revive rejected: " + e.getMessage());
      }
   }

   private static int playerRelease(CommandContext<CommandSourceStack> c) {
      try {
         ServerPlayer target = EntityArgument.getPlayer(c, "target");
         PlayerRecord p = CoreRuntime.releaseStaff(target);
         return ok(c, p.lastName() + " changed to UNASSIGNED and CREATIVE; Gulag enforcement disabled. Re-enroll to compete.");
      } catch (Exception e) {
         return fail(c, "Release rejected: " + e.getMessage());
      }
   }

   private static int snapshot(CommandContext<CommandSourceStack> c) {
      try {
         ServerPlayer target = EntityArgument.getPlayer(c, "target");
         RecoveryStore.Snapshot s = RecoveryRuntime.snapshot(((CommandSourceStack)c.getSource()).getServer(), target);
         String var10001 = target.getName().getString();
         return ok(c, "Snapshot saved for " + var10001 + " | ID=" + s.id() + " | bytes=" + s.bytes() + " | sha256=" + s.sha256().substring(0, 16) + "... | FULL vanilla playerdata");
      } catch (Exception e) {
         return fail(c, "Snapshot failed: " + e.getMessage());
      }
   }

   private static int latest(CommandContext<CommandSourceStack> c) {
      try {
         String identifier = StringArgumentType.getString(c, "target");
         PlayerRecord record = CoreRuntime.requirePlayers().findSaved(identifier);
         if (record == null) {
            return fail(c, "No saved player record for " + identifier + "; use a known name or UUID");
         } else {
            Optional<RecoveryStore.Snapshot> s = RecoveryRuntime.latest(((CommandSourceStack)c.getSource()).getServer(), record.uuid());
            if (s.isEmpty()) {
               return ok(c, "No snapshot exists for " + record.lastName());
            } else {
               RecoveryStore.Snapshot x = (RecoveryStore.Snapshot)s.get();
               String var10001 = record.lastName();
               return ok(c, "Verified latest for " + var10001 + " [" + String.valueOf(record.uuid()) + "] | ID=" + x.id() + " | run=" + x.runId() + " | bytes=" + x.bytes() + " | SHA256 OK");
            }
         }
      } catch (Exception e) {
         return fail(c, "Snapshot verification failed: " + e.getMessage());
      }
   }

   private static int transition(CommandContext<CommandSourceStack> c, EventEngine.Action action) {
      try {
         EventEngine.Transition result = CoreRuntime.perform(action);
         String var10001 = String.valueOf(result.before().phase());
         return ok(c, "Core " + var10001 + " -> " + String.valueOf(result.after().phase()) + " (rev " + result.after().revision() + ")");
      } catch (Exception e) {
         return fail(c, "No changes applied: " + e.getMessage());
      }
   }

   private static int ok(CommandContext<CommandSourceStack> c, String msg) {
      ((CommandSourceStack)c.getSource()).sendSuccess(() -> Component.literal("[MS Core] " + msg), false);
      return 1;
   }

   private static int fail(CommandContext<CommandSourceStack> c, String msg) {
      ((CommandSourceStack)c.getSource()).sendFailure(Component.literal("[MS Core] " + msg));
      return 0;
   }
}
