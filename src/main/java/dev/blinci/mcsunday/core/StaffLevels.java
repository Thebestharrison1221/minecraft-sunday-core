package dev.blinci.mcsunday.core;

import java.util.function.Predicate;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.permissions.Permissions;

// who can run which staff command. op levels: 1 moderator, 2 gamemaster, 3 admin, 4 owner
final class StaffLevels {
   // looking: status, lists, inspect
   static final Predicate<CommandSourceStack> VIEW = src -> src.permissions().hasPermission(Permissions.COMMANDS_MODERATOR);
   // running the event: lifecycle, player corrections, Gulag fights, director cues, duo locks, settings
   static final Predicate<CommandSourceStack> RUN = src -> src.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER);
   // can't be undone: reset, reload from disk, closing the Gulag for the run
   static final Predicate<CommandSourceStack> ADMIN = src -> src.permissions().hasPermission(Permissions.COMMANDS_ADMIN);

   private StaffLevels() {
   }
}
