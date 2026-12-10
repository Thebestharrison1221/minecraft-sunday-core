package dev.blinci.mcsunday.core;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.level.GameType;

// test helpers: fake players that go through the real join/leave path, and a clean event state
final class Sim {
   private Sim() {
   }

   static MinecraftServer server(GameTestHelper helper) {
      return helper.getLevel().getServer();
   }

   static UUID uuid(String name) {
      return UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes(StandardCharsets.UTF_8));
   }

   // same name = same UUID, so a second join is a reconnect and loads the saved playerdata
   static ServerPlayer join(MinecraftServer server, String name) {
      return join(server, uuid(name), name);
   }

   static ServerPlayer join(MinecraftServer server, UUID id, String name) {
      GameProfile profile = new GameProfile(id, name);
      CommonListenerCookie cookie = CommonListenerCookie.createInitial(profile, false);
      ServerPlayer player = new ServerPlayer(server, server.overworld(), profile, cookie.clientInformation());
      Connection connection = new Connection(PacketFlow.SERVERBOUND);
      new EmbeddedChannel(connection);
      server.getPlayerList().placeNewPlayer(connection, player, cookie);
      clientLoaded(player);
      // the test server forces creative; the event server runs survival. anything else was set by the mod on join
      if (player.gameMode.getGameModeForPlayer() == GameType.CREATIVE) {
         player.setGameMode(GameType.SURVIVAL);
      }
      return player;
   }

   // a real client sends this once the world has loaded; until then the player cannot be hurt
   static void clientLoaded(ServerPlayer player) {
      player.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
   }

   static void leave(ServerPlayer player) {
      player.level().getServer().getPlayerList().remove(player);
   }

   static int command(MinecraftServer server, String command) {
      try {
         return server.getCommands().getDispatcher().execute(command, server.createCommandSourceStack());
      } catch (Exception e) {
         throw new AssertionError("/" + command + " threw " + e.getMessage(), e);
      }
   }

   static void perform(EventEngine.Action action) {
      try {
         CoreRuntime.perform(action);
      } catch (Exception e) {
         throw new AssertionError(action + " failed: " + e.getMessage(), e);
      }
   }

   // everyone offline and back to IDLE. tests that start gulag matches void them before finishing
   static void cleanSlate(MinecraftServer server) {
      for (ServerPlayer p : new ArrayList<>(server.getPlayerList().getPlayers())) {
         leave(p);
      }
      Phase phase = CoreApi.state().phase();
      if (phase == Phase.LIVE || phase == Phase.PAUSED) {
         perform(EventEngine.Action.FINISH);
      }
      if (CoreApi.state().phase() != Phase.IDLE) {
         perform(EventEngine.Action.RESET);
      }
   }

   // PREPARED run with the given players online and enrolled
   static ServerPlayer[] preparedWith(MinecraftServer server, String... names) {
      cleanSlate(server);
      perform(EventEngine.Action.PREPARE);
      ServerPlayer[] players = new ServerPlayer[names.length];
      for (int i = 0; i < names.length; i++) {
         players[i] = join(server, names[i]);
         try {
            CoreRuntime.enroll(players[i]);
         } catch (Exception e) {
            throw new AssertionError("enroll " + names[i] + " failed", e);
         }
      }
      return players;
   }

   static ServerPlayer[] liveWith(MinecraftServer server, String... names) {
      ServerPlayer[] players = preparedWith(server, names);
      perform(EventEngine.Action.START);
      return players;
   }

   static PlayerRecord record(String name) {
      return CoreRuntime.requirePlayers().get(uuid(name));
   }

   // failures inside delayed steps must go through the helper, or they crash the test server
   static void guard(GameTestHelper helper, Runnable step) {
      try {
         step.run();
      } catch (AssertionError | RuntimeException e) {
         helper.fail(e.toString());
      }
   }

   static void check(boolean condition, String message) {
      if (!condition) {
         throw new AssertionError(message);
      }
   }

   static <T> void same(T expected, T actual, String what) {
      if (expected == null ? actual != null : !expected.equals(actual)) {
         throw new AssertionError(what + ": expected " + expected + " but was " + actual);
      }
   }
}
