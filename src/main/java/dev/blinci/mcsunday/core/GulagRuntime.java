package dev.blinci.mcsunday.core;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.Map.Entry;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.levelgen.Heightmap.Types;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;

final class GulagRuntime {
   private static MinecraftServer server;
   private static GulagSessionStore store;
   private static GulagSession session;
   private static boolean loadFailed;
   private static Path exitPoolPath;
   private static GulagExitPool exitPool;
   private static boolean exitPoolLoadFailed;
   private static int spectatorTick;
   private static long lastAutoStartErrorAt;
   private static int lastRemovedEndermen;
   private static boolean pendingInitialMobSweep;
   private static final Map<UUID, Long> protectionExpires = new HashMap();
   private static final GulagSession.Position GALLERY = new GulagSession.Position("minecraft:the_end", (double)497.5F, (double)52.0F, (double)552.5F, 0.0F, 0.0F);
   private static final GulagSession.Position FINAL_SPECTATOR = new GulagSession.Position("minecraft:overworld", (double)0.5F, (double)120.0F, (double)0.5F, 0.0F, 0.0F);
   private static final double GALLERY_TETHER_BLOCKS = (double)18.0F;
   private static final double FINAL_TETHER_BLOCKS = (double)8.0F;
   private static final long RECONNECT_GRACE_MS = 20000L;
   private static final Map<UUID, Long> disconnectedSince = new HashMap();

   private GulagRuntime() {
   }

   static void onStarted(MinecraftServer gameServer) {
      server = gameServer;
      store = new GulagSessionStore(gameServer.getWorldPath(LevelResource.ROOT).resolve("data/minecraft_sunday/gulag-session.properties"));
      session = null;
      loadFailed = false;
      exitPoolLoadFailed = false;
      exitPoolPath = gameServer.getWorldPath(LevelResource.ROOT).resolve("data/minecraft_sunday/gulag-exits.properties");

      try {
         exitPool = GulagExitPool.load(exitPoolPath);
      } catch (IOException ex) {
         exitPoolLoadFailed = true;
         exitPool = null;
         MinecraftSundayCore.LOGGER.error("Gulag safe exit pool unreadable; revival fallback disabled", ex);
      }

      spectatorTick = 0;
      lastAutoStartErrorAt = 0L;
      lastRemovedEndermen = 0;
      pendingInitialMobSweep = true;
      protectionExpires.clear();
      disconnectedSince.clear();

      try {
         EventState current = CoreApi.state();
         if (!current.runId().isBlank()) {
            session = store.load(current.runId());
            MinecraftSundayCore.LOGGER.info("Gulag session recovered: {} attempts, {} matches, {} arenas", new Object[]{session.coordinator().attempts().entries().size(), session.coordinator().matches().matches().size(), session.arenas().size()});
         }
      } catch (Exception ex) {
         loadFailed = true;
         MinecraftSundayCore.LOGGER.error("Gulag journal load FAILED. Gulag commands disabled; core remains available", ex);
      }

   }

   static void onStopped() {
      server = null;
      store = null;
      session = null;
      loadFailed = false;
      exitPoolPath = null;
      exitPool = null;
      exitPoolLoadFailed = false;
      protectionExpires.clear();
      disconnectedSince.clear();
      spectatorTick = 0;
      lastAutoStartErrorAt = 0L;
      lastRemovedEndermen = 0;
      pendingInitialMobSweep = false;
   }

   private static GulagSession current() throws IOException {
      if (loadFailed) {
         throw new IllegalStateException("Gulag journal could not load; check logs and backups");
      } else if (store != null && server != null) {
         EventState core = CoreApi.state();
         if (!core.runId().isBlank() && core.phase() != Phase.IDLE && core.phase() != Phase.FINISHED) {
            if (session == null || !session.runId().equals(core.runId())) {
               session = store.load(core.runId());
            }

            return session;
         } else {
            throw new IllegalStateException("Prepare an active event first");
         }
      } else {
         throw new IllegalStateException("Gulag not initialized");
      }
   }

   private static void save(GulagSession changed) throws IOException {
      store.save(changed);
      session = changed;
   }

   private static void playablePhase() {
      Phase phase = CoreApi.state().phase();
      if (phase != Phase.LIVE && phase != Phase.PAUSED) {
         throw new IllegalStateException("Gulag fights require LIVE or PAUSED event");
      }
   }

   static String health() {
      if (store == null) {
         return "not started";
      } else if (loadFailed) {
         return "JOURNAL UNREADABLE (gulag-session.properties)";
      } else {
         return exitPoolLoadFailed ? "ok, but the safe exit pool is unreadable" : "ok";
      }
   }

   static boolean hasPendingMatches() {
      try {
         Phase phase = CoreApi.state().phase();
         // FINISH already refused to run with matches open, and current() rejects FINISHED, which used to block RESET forever
         if (store != null && phase != Phase.IDLE && phase != Phase.FINISHED) {
            return current().coordinator().matches().activeCount() != 0;
         } else {
            return false;
         }
      } catch (RuntimeException | IOException var1) {
         return true;
      }
   }

   static String overview() throws IOException {
      GulagSession s = current();
      long queued = s.coordinator().attempts().entries().values().stream().filter((e) -> e.status() == GulagLedger.Status.QUEUED).count();
      String var10000 = s.runId();
      return "run=" + var10000 + " | " + (s.closed() ? "CLOSED" : "OPEN") + " | arenas=" + s.arenas().size() + " | queued=" + queued + " (15s auto-match) | matches=" + s.coordinator().matches().matches().size() + " | active=" + s.coordinator().matches().activeCount();
   }

   private static GulagExitPool pool() {
      if (!exitPoolLoadFailed && exitPool != null) {
         return exitPool;
      } else {
         throw new IllegalStateException("safe exit pool unavailable; check server logs");
      }
   }

   static String exitsList() {
      GulagExitPool current = pool();
      if (current.slots().isEmpty()) {
         return "0/10 configured; stand on safe Overworld ground and use /msgulag exits add";
      } else {
         int var10002 = current.slots().size();
         StringBuilder sb = new StringBuilder(var10002 + "/10 configured; next rotation slot=" + current.nextSlot());
         current.slots().entrySet().stream().sorted(Entry.comparingByKey()).forEach((e) -> sb.append(" | #").append(e.getKey()).append(" x=").append(((GulagExitPool.Exit)e.getValue()).x()).append(" z=").append(((GulagExitPool.Exit)e.getValue()).z()));
         return sb.toString();
      }
   }

   static String exitsAdd(ServerPlayer staff) throws IOException {
      current();
      Phase phase = CoreApi.state().phase();
      if (phase != Phase.PREPARED && phase != Phase.PAUSED) {
         throw new IllegalStateException("Configure exits during PREPARED or PAUSED");
      } else if (staff.level() != server.overworld()) {
         throw new IllegalStateException("Stand in the Overworld to add a safe exit");
      } else {
         int x = staff.blockPosition().getX();
         int z = staff.blockPosition().getZ();
         GulagSession.Position validated = safeSurfaceExit(staff, x, z);
         if (validated == null) {
            throw new IllegalStateException("No safe surface landing at these X/Z; need solid ground, 2 air blocks, inside border, no nearby living contestants");
         } else {
            for(GulagExitPool.Exit existing : pool().slots().values()) {
               if (existing.x() == x && existing.z() == z) {
                  throw new IllegalArgumentException("duplicate exit");
               }
            }

            GulagExitPool changed = pool().add(new GulagExitPool.Exit(x, z));
            GulagExitPool.save(exitPoolPath, changed);
            exitPool = changed;
            return "Registered safe exit at " + x + "," + (int)validated.y() + "," + z + ". " + exitsList();
         }
      }
   }

   static String exitsRemove(int slot) throws IOException {
      current();
      Phase phase = CoreApi.state().phase();
      if (phase != Phase.PREPARED && phase != Phase.PAUSED) {
         throw new IllegalStateException("Edit exits during PREPARED or PAUSED");
      } else {
         GulagExitPool changed = pool().remove(slot);
         GulagExitPool.save(exitPoolPath, changed);
         exitPool = changed;
         return "Removed exit #" + slot + "; " + exitsList();
      }
   }

   static String arenaInfo(String name) throws IOException {
      GulagSession.Arena a = (GulagSession.Arena)current().arenas().get(GulagSession.requireName(name));
      return a == null ? "Arena not configured: " + name : name + " | A=" + loc(a.a()) + " | B=" + loc(a.b()) + " | exit=" + loc(a.exit()) + " | ready=" + a.configured();
   }

   private static String loc(GulagSession.Position p) {
      return p == null ? "unset" : p.dimension() + " " + (int)p.x() + "," + (int)p.y() + "," + (int)p.z();
   }

   static void setPoint(String arena, String slot, ServerPlayer staff) throws IOException {
      EventState state = CoreApi.state();
      if (state.phase() != Phase.PREPARED && state.phase() != Phase.PAUSED) {
         throw new IllegalStateException("Arena setup requires PREPARED or PAUSED (avoid moving points mid-fight)");
      } else {
         GulagSession.Position here = new GulagSession.Position(staff.level().dimension().identifier().toString(), staff.getX(), staff.getY(), staff.getZ(), staff.getYRot(), staff.getXRot());
         save(current().setPoint(arena, slot, here));
         pendingInitialMobSweep = true;
      }
   }

   static void queue(ServerPlayer contestant) throws IOException {
      playablePhase();
      GulagSession old = current();
      PlayerRecord record = CoreRuntime.requirePlayers().get(contestant.getUUID());
      save(old.queue(contestant.getUUID(), record, Instant.now().getEpochSecond()));
   }

   static String inspect(String name) throws IOException {
      GulagSession s = current();
      PlayerRecord record = CoreRuntime.requirePlayers().findSaved(name);
      if (record == null) {
         return "No saved contestant " + name;
      } else {
         GulagLedger.Entry entry = s.coordinator().attempts().get(record.uuid());
         GulagMatches.Match match = s.matchFor(record.uuid());
         GulagSession.Score score = match == null ? null : (GulagSession.Score)s.scores().get(match.id());
         String var10000 = record.lastName();
         return var10000 + " | core=" + String.valueOf(record.participation()) + " | gulag=" + String.valueOf(entry == null ? "NOT_QUEUED" : entry.status()) + " | match=" + (match == null ? "none" : String.valueOf(match.id()) + " [" + String.valueOf(match.result()) + "]") + (score == null ? "" : " | score=" + score.aHits() + ":" + score.bHits());
      }
   }

   static UUID begin(String arena, ServerPlayer a, ServerPlayer b) throws IOException {
      playablePhase();
      if (current().closed()) {
         throw new IllegalStateException("Gulag closed");
      } else if (a.getUUID().equals(b.getUUID())) {
         throw new IllegalArgumentException("need two different contestants");
      } else if (!a.isDeadOrDying() && !b.isDeadOrDying()) {
         GulagSession old = current();
         GulagSession.Arena points = (GulagSession.Arena)old.arenas().get(GulagSession.requireName(arena));
         if (points != null && points.configured()) {
            validateDestination(points.a());
            validateDestination(points.b());
            requireEmptyInventory(a);
            requireEmptyInventory(b);
            PlayerRecord ra = CoreRuntime.requirePlayers().get(a.getUUID());
            PlayerRecord rb = CoreRuntime.requirePlayers().get(b.getUUID());
            if (ra != null && rb != null && ra.participation() == Participation.ELIMINATED && rb.participation() == Participation.ELIMINATED && old.runId().equals(ra.runId()) && old.runId().equals(rb.runId())) {
               UUID matchId = UUID.randomUUID();
               save(old.begin(matchId, a.getUUID(), b.getUUID(), arena, Instant.now().getEpochSecond()));
               stage(a, points.a());
               stage(b, points.b());
               PlayerList var10000 = server.getPlayerList();
               String var10001 = a.getName().getString();
               var10000.broadcastSystemMessage(Component.literal("[Gulag] " + var10001 + " vs " + b.getName().getString() + "! First to 3 sword hits."), false);
               return matchId;
            } else {
               throw new IllegalStateException("both players must be Core-eliminated in this run");
            }
         } else {
            throw new IllegalStateException("Arena not configured");
         }
      } else {
         throw new IllegalStateException("both contestants must respawn before beginning Gulag");
      }
   }

   static void resume(UUID matchId) throws IOException {
      playablePhase();
      GulagSession s = current();
      if (s.closed()) {
         throw new IllegalStateException("Gulag closed; cannot resume");
      } else {
         GulagMatches.Match match = s.coordinator().matches().get(matchId);
         if (match != null && match.active()) {
            GulagSession.Arena points = (GulagSession.Arena)s.arenas().get(match.arena());
            if (points != null && points.configured()) {
               ServerPlayer a = online(match.a());
               ServerPlayer b = online(match.b());
               stage(a, points.a());
               stage(b, points.b());
            } else {
               throw new IllegalStateException("arena configuration missing");
            }
         } else {
            throw new IllegalStateException("not an active match");
         }
      }
   }

   static String voidMatch(UUID matchId) throws IOException {
      GulagSession old = current();
      GulagMatches.Match match = old.coordinator().matches().get(matchId);
      if (match == null) {
         throw new IllegalStateException("match not found");
      } else {
         save(old.voidMatch(matchId, Instant.now().getEpochSecond()));
         spectatorRouteIfOnline(match.a());
         spectatorRouteIfOnline(match.b());
         return "Match VOID. Both attempts consumed. No winner or automatic retry.";
      }
   }

   static String returnWinner(ServerPlayer winner) throws IOException {
      playablePhase();
      GulagSession s = current();
      GulagMatches.Match match = s.matchFor(winner.getUUID());
      PlayerRecord record = CoreRuntime.requirePlayers().get(winner.getUUID());
      if (match != null && !match.active() && match.result() != GulagMatches.Result.VOID && (match.result() == GulagMatches.Result.A_WON && match.a().equals(winner.getUUID()) || match.result() == GulagMatches.Result.B_WON && match.b().equals(winner.getUUID()))) {
         if (record != null && record.participation() == Participation.ELIMINATED && record.runId().equals(s.runId())) {
            GulagSession.Position safeLanding = findSafeDropWithFallback(winner, (GulagSession.Arena)s.arenas().get(match.arena()));
            teleport(winner, safeLanding);
            CoreRuntime.reviveFromGulag(winner, s.coordinator().attempts());
            winner.setGameMode(GameType.SURVIVAL);
            protectionExpires.put(winner.getUUID(), System.currentTimeMillis() + 10000L);
            server.getPlayerList().broadcastSystemMessage(Component.literal("[MS Gulag] " + winner.getName().getString() + " has returned to the event!"), false);
            return winner.getName().getString() + " revived in safe random Overworld drop; 10s attack-cancelled protection.";
         } else {
            throw new IllegalStateException("winner already returned, or not eliminated in this run");
         }
      } else {
         throw new IllegalStateException("contestant has no confirmed Gulag victory");
      }
   }

   static void onEliminationRecorded(ServerPlayer player) {
      protectionExpires.remove(player.getUUID());

      try {
         enqueueIfEligible(player.getUUID());
      } catch (RuntimeException | IOException e) {
         MinecraftSundayCore.LOGGER.error("Gulag auto-queue failed for {} (retry on respawn/join)", player.getName().getString(), e);
      }

   }

   private static void enqueueIfEligible(UUID uuid) throws IOException {
      GulagSession s = current();
      if (!s.closed() && s.coordinator().attempts().get(uuid) == null) {
         PlayerRecord record = CoreRuntime.requirePlayers().get(uuid);
         if (record != null && record.participation() == Participation.ELIMINATED && record.runId().equals(s.runId())) {
            save(s.queue(uuid, record, Instant.now().getEpochSecond()));
            ServerPlayer queued = server.getPlayerList().getPlayer(uuid);
            if (queued != null) {
               queued.sendSystemMessage(Component.literal("[Gulag] Queued: 15 seconds before matching; wait in the stands."));
            }

         }
      }
   }

   static void onEliminatedPresence(ServerPlayer player) {
      disconnectedSince.remove(player.getUUID());

      try {
         if (player.isDeadOrDying()) {
            return;
         }

         GulagSession s = current();
         GulagMatches.Match active = s.activeFor(player.getUUID());
         if (active != null) {
            GulagSession.Arena arena = (GulagSession.Arena)s.arenas().get(active.arena());
            if (arena != null && arena.configured()) {
               stage(player, active.a().equals(player.getUUID()) ? arena.a() : arena.b());
            }

            return;
         }

         enqueueIfEligible(player.getUUID());
         GulagMatches.Match won = s.matchFor(player.getUUID());
         if (!s.closed() && won != null && !won.active() && (won.result() == GulagMatches.Result.A_WON && won.a().equals(player.getUUID()) || won.result() == GulagMatches.Result.B_WON && won.b().equals(player.getUUID()))) {
            try {
               returnWinner(player);
               return;
            } catch (IllegalStateException ex) {
               MinecraftSundayCore.LOGGER.warn("Winner {} pending safe return: {}", player.getName().getString(), ex.getMessage());
            }
         }

         routeGalleryOrFinal(player, s.closed());
      } catch (RuntimeException | IOException e) {
         MinecraftSundayCore.LOGGER.error("Failed spectator routing for {}", player.getName().getString(), e);
      }

   }

   static String spectate(ServerPlayer player) throws IOException {
      GulagSession s = current();
      PlayerRecord rec = CoreRuntime.requirePlayers().get(player.getUUID());
      if (rec != null && s.runId().equals(rec.runId()) && rec.participation() == Participation.ELIMINATED) {
         if (s.activeFor(player.getUUID()) != null) {
            throw new IllegalStateException("cannot move an active duelist");
         } else {
            onEliminatedPresence(player);
            String var10000 = player.getName().getString();
            return var10000 + " sent to " + (s.closed() ? "final spectators" : "Gulag gallery");
         }
      } else {
         throw new IllegalStateException("only eliminated players can enter the spectator gallery");
      }
   }

   static String close() throws IOException {
      GulagSession s = current();
      GulagSession changed = s.close(Instant.now().getEpochSecond());
      long voided = (long)s.coordinator().matches().activeCount();
      save(changed);
      int moved = 0;

      for(ServerPlayer p : server.getPlayerList().getPlayers()) {
         PlayerRecord rec = CoreRuntime.requirePlayers().get(p.getUUID());
         if (rec != null && changed.runId().equals(rec.runId()) && rec.participation() == Participation.ELIMINATED && !p.isDeadOrDying()) {
            routeGalleryOrFinal(p, true);
            ++moved;
         }
      }

      server.getPlayerList().broadcastSystemMessage(Component.literal("[MS Gulag] The Gulag is CLOSED. Eliminated contestants now spectate the finale."), false);
      return "CLOSED permanently for this run; voided=" + voided + " pending fights; sent=" + moved + " online eliminated players to overworld 0,120,0. Offline eliminated players route on reconnect.";
   }

   static void onTick() {
      if (server != null && ++spectatorTick % 4 == 0 && !loadFailed) {
         try {
            EventState state = CoreApi.state();
            if (state.phase() != Phase.LIVE && state.phase() != Phase.PAUSED) {
               return;
            }

            if (state.phase() == Phase.PAUSED) {
               disconnectedSince.clear();
            }

            GulagSession s = current();

            for(ServerPlayer player : server.getPlayerList().getPlayers()) {
               if (!player.isDeadOrDying()) {
                  PlayerRecord record = CoreRuntime.requirePlayers().get(player.getUUID());
                  if (record != null && state.runId().equals(record.runId()) && record.participation() == Participation.ELIMINATED && s.activeFor(player.getUUID()) == null) {
                     routeGalleryOrFinal(player, s.closed());
                  }
               }
            }

            protectionExpires.entrySet().removeIf((e) -> (Long)e.getValue() <= System.currentTimeMillis());
            if (pendingInitialMobSweep) {
               clearArenaEndermen(s);
               pendingInitialMobSweep = false;
            }

            if (spectatorTick % 20 == 0 && state.phase() == Phase.LIVE && !s.closed()) {
               resolveDisconnectedMatches(s);
               autoMatchQueued();
            }
         } catch (RuntimeException | IOException ex) {
            MinecraftSundayCore.LOGGER.error("Gulag gallery/queue tick failed", ex);
         }

      }
   }

   private static void resolveDisconnectedMatches(GulagSession snapshot) throws IOException {
      long nowMs = System.currentTimeMillis();

      for(GulagMatches.Match match : snapshot.coordinator().matches().matches().values()) {
         if (match.active()) {
            ServerPlayer a = server.getPlayerList().getPlayer(match.a());
            ServerPlayer b = server.getPlayerList().getPlayer(match.b());
            boolean aGone = a == null || a.isDeadOrDying();
            boolean bGone = b == null || b.isDeadOrDying();
            if (!aGone) {
               disconnectedSince.remove(match.a());
            } else {
               disconnectedSince.putIfAbsent(match.a(), nowMs);
            }

            if (!bGone) {
               disconnectedSince.remove(match.b());
            } else {
               disconnectedSince.putIfAbsent(match.b(), nowMs);
            }

            boolean aExpired = aGone && nowMs - (Long)disconnectedSince.get(match.a()) >= 20000L;
            boolean bExpired = bGone && nowMs - (Long)disconnectedSince.get(match.b()) >= 20000L;
            if (aExpired || bExpired) {
               GulagSession old = current();
               if (old.activeFor(match.a()) != null) {
                  if ((!aGone || !bGone) && (!aExpired || !bExpired)) {
                     UUID loser = aExpired ? match.a() : match.b();
                     UUID winnerId = aExpired ? match.b() : match.a();
                     ServerPlayer winner = server.getPlayerList().getPlayer(winnerId);
                     if (winner != null && !winner.isDeadOrDying()) {
                        save(old.forfeit(match.id(), loser, Instant.now().getEpochSecond()));
                        MinecraftSundayCore.LOGGER.info("Gulag match {}: {} forfeited after disconnect grace", match.id(), loser);

                        try {
                           returnWinner(winner);
                        } catch (IOException | RuntimeException ex) {
                           MinecraftSundayCore.LOGGER.error("Forfeit winner {} remains eligible for staff /msgulag return", winnerId, ex);
                           spectatorRouteIfOnline(winnerId);
                        }
                     } else {
                        save(old.voidMatch(match.id(), Instant.now().getEpochSecond()));
                     }
                  } else {
                     save(old.voidMatch(match.id(), Instant.now().getEpochSecond()));
                     MinecraftSundayCore.LOGGER.warn("Gulag match {} voided after both fighters disconnected", match.id());
                  }

                  disconnectedSince.remove(match.a());
                  disconnectedSince.remove(match.b());
               }
            }
         }
      }

   }

   static boolean allowEntityLoad(Entity entity, ServerLevel level, boolean loadedFromDisk) {
      return !(entity instanceof EnderMan) || level.dimension() != Level.END;
   }

   private static void clearArenaEndermen(GulagSession s) {
      ServerLevel level = server.getLevel(Level.END);
      if (level != null) {
         int removed = 0;

         for(GulagSession.Arena arena : s.arenas().values()) {
            if (arena != null && arena.configured() && arena.a() != null && arena.b() != null) {
               GulagSession.Position a = arena.a();
               GulagSession.Position b = arena.b();
               if ("minecraft:the_end".equals(a.dimension()) && a.dimension().equals(b.dimension())) {
                  double x0 = Math.min(Math.min(a.x(), b.x()), GALLERY.x()) - (double)100.0F;
                  double x1 = Math.max(Math.max(a.x(), b.x()), GALLERY.x()) + (double)100.0F;
                  double z0 = Math.min(Math.min(a.z(), b.z()), GALLERY.z()) - (double)100.0F;
                  double z1 = Math.max(Math.max(a.z(), b.z()), GALLERY.z()) + (double)100.0F;
                  AABB region = new AABB(x0, (double)-64.0F, z0, x1, (double)320.0F, z1);

                  for(EnderMan mob : level.getEntitiesOfClass(EnderMan.class, region)) {
                     mob.discard();
                     ++removed;
                  }
               }
            }
         }

         lastRemovedEndermen = removed;
         if (removed > 0) {
            MinecraftSundayCore.LOGGER.info("Gulag startup: cleared {} legacy Endermen", removed);
         }

      }
   }

   private static void autoMatchQueued() throws IOException {
      GulagSession s = current();
      long now = Instant.now().getEpochSecond();
      Set<UUID> onlineIds = new HashSet();

      for(ServerPlayer player : server.getPlayerList().getPlayers()) {
         if (!player.isDeadOrDying() && player.getInventory().isEmpty()) {
            onlineIds.add(player.getUUID());
         }
      }

      for(String arena : s.arenas().keySet().stream().sorted().toList()) {
         GulagSession.Arena positions = (GulagSession.Arena)s.arenas().get(arena);
         if (positions != null && positions.configured()) {
            boolean busy = s.coordinator().matches().matches().values().stream().anyMatch((m) -> m.active() && m.arena().equals(arena));
            if (!busy) {
               GulagQueuePlanner.Pair pair = GulagQueuePlanner.nextPair(s, CoreRuntime.requirePlayers(), now, onlineIds);
               if (pair == null) {
                  break;
               }

               ServerPlayer first = server.getPlayerList().getPlayer(pair.a());
               ServerPlayer second = server.getPlayerList().getPlayer(pair.b());
               if (first == null || second == null) {
                  break;
               }

               try {
                  begin(arena, first, second);
                  s = current();
               } catch (IOException ex) {
                  throw ex;
               } catch (RuntimeException ex) {
                  if (System.currentTimeMillis() - lastAutoStartErrorAt > 30000L) {
                     lastAutoStartErrorAt = System.currentTimeMillis();
                     MinecraftSundayCore.LOGGER.warn("Gulag auto-match held: {}", ex.getMessage());
                  }
                  break;
               }
            }
         }
      }

      if (now % 5L == 0L) {
         for(Map.Entry<UUID, GulagLedger.Entry> entry : s.coordinator().attempts().entries().entrySet()) {
            if (((GulagLedger.Entry)entry.getValue()).status() == GulagLedger.Status.QUEUED) {
               ServerPlayer player = server.getPlayerList().getPlayer((UUID)entry.getKey());
               if (player != null) {
                  long remain = Math.max(0L, 15L - (now - ((GulagLedger.Entry)entry.getValue()).updatedEpochSeconds()));
                  player.sendSystemMessage(Component.literal(remain > 0L ? "Gulag queue: " + remain + "s until eligible (needs 2 players)" : "Gulag queue: ready, waiting for opponent"), true);
               }
            }
         }
      }

   }

   static void onPlayerLeave(UUID id) {
      if (id != null) {
         disconnectedSince.remove(id);
      }

   }

   static void onAggressiveAction(ServerPlayer attacker) {
      if (attacker != null) {
         protectionExpires.remove(attacker.getUUID());
      }

   }

   static boolean hasRevivalProtection(ServerPlayer victim) {
      Long expires = (Long)protectionExpires.get(victim.getUUID());
      if (expires == null) {
         return false;
      } else if (System.currentTimeMillis() >= expires) {
         protectionExpires.remove(victim.getUUID());
         return false;
      } else {
         return true;
      }
   }

   private static boolean near(ServerPlayer player, GulagSession.Position p, double distance) {
      if (!player.level().dimension().identifier().toString().equals(p.dimension())) {
         return false;
      } else {
         double dx = player.getX() - p.x();
         double dy = player.getY() - p.y();
         double dz = player.getZ() - p.z();
         return dx * dx + dy * dy + dz * dz <= distance * distance;
      }
   }

   private static void routeGalleryOrFinal(ServerPlayer player, boolean closed) {
      GameType desired = closed ? GameType.SPECTATOR : GameType.ADVENTURE;
      GulagSession.Position point = closed ? FINAL_SPECTATOR : GALLERY;
      if (player.gameMode.getGameModeForPlayer() != desired) {
         player.setGameMode(desired);
      }

      if (!near(player, point, closed ? (double)8.0F : (double)18.0F)) {
         teleport(player, point);
      }

   }

   static boolean cancelGalleryDamage(ServerPlayer victim, ServerPlayer attacker) {
      try {
         EventState state = CoreApi.state();
         if (state.phase() != Phase.LIVE && state.phase() != Phase.PAUSED) {
            return false;
         } else {
            GulagSession s = current();
            if (s.closed()) {
               return false;
            } else {
               return galleryAttendee(victim, s, state) || galleryAttendee(attacker, s, state);
            }
         }
      } catch (RuntimeException | IOException ex) {
         MinecraftSundayCore.LOGGER.error("Gulag gallery damage guard failed", ex);
         return session != null && !session.closed() && (galleryAttendee(victim, session, CoreApi.state()) || galleryAttendee(attacker, session, CoreApi.state()));
      }
   }

   static boolean isGalleryAttendee(ServerPlayer player) {
      try {
         EventState state = CoreApi.state();
         return player != null && (state.phase() == Phase.LIVE || state.phase() == Phase.PAUSED) && !current().closed() && galleryAttendee(player, current(), state);
      } catch (RuntimeException | IOException var2) {
         return false;
      }
   }

   private static boolean galleryAttendee(ServerPlayer player, GulagSession s, EventState state) {
      if (player != null && s.activeFor(player.getUUID()) == null) {
         PlayerRecord rec = CoreRuntime.requirePlayers().get(player.getUUID());
         return rec != null && rec.participation() == Participation.ELIMINATED && rec.runId().equals(state.runId());
      } else {
         return false;
      }
   }

   static boolean inActiveMatch(UUID id) {
      try {
         return current().activeFor(id) != null;
      } catch (RuntimeException | IOException var2) {
         return false;
      }
   }

   static GulagSession.Position planStaffReturn(ServerPlayer player) {
      return findSafeDrop(player);
   }

   static void staffReturn(ServerPlayer player, GulagSession.Position position) {
      teleport(player, position);
      player.setGameMode(GameType.SURVIVAL);
      player.setHealth(player.getMaxHealth());
      protectionExpires.put(player.getUUID(), System.currentTimeMillis() + 10000L);
   }

   static void onStaffCorrected(UUID uuid) {
      protectionExpires.remove(uuid);
      disconnectedSince.remove(uuid);

      try {
         GulagSession s = current();
         GulagSession changed = s.forgetQueued(uuid);
         if (changed != s) {
            save(changed);
         }
      } catch (RuntimeException | IOException ex) {
         MinecraftSundayCore.LOGGER.error("Staff override saved in roster but Gulag queue cleanup failed for {}", uuid, ex);
      }

   }

   private static void spectatorRouteIfOnline(UUID uuid) {
      if (server != null) {
         ServerPlayer p = server.getPlayerList().getPlayer(uuid);
         if (p != null && !p.isDeadOrDying()) {
            onEliminatedPresence(p);
         }

      }
   }

   private static GulagSession.Position findSafeDropWithFallback(ServerPlayer winner, GulagSession.Arena arena) {
      try {
         return findSafeDrop(winner);
      } catch (IllegalStateException noRandomDrop) {
         GulagExitPool configured = pool();

         for(int slot : configured.rotation()) {
            GulagExitPool.Exit exit = (GulagExitPool.Exit)configured.slots().get(slot);
            GulagSession.Position safe = safeSurfaceExit(winner, exit.x(), exit.z());
            if (safe != null) {
               try {
                  GulagExitPool changed = configured.used(slot);
                  GulagExitPool.save(exitPoolPath, changed);
                  exitPool = changed;
               } catch (IOException ex) {
                  throw new IllegalStateException("Failed to persist exit rotation; revival deferred", ex);
               }

               MinecraftSundayCore.LOGGER.info("Gulag winner {} assigned validated rotating fallback #{}", winner.getName().getString(), slot);
               return safe;
            }
         }

         throw new IllegalStateException("No safe random drop or safe configured fallback in 10 slots. Add up to 10 safe Overworld exits using /msgulag exits add; winner remains in Gulag. " + noRandomDrop.getMessage());
      }
   }

   private static GulagSession.Position safeSurfaceExit(ServerPlayer winner, int x, int z) {
      if (server == null) {
         return null;
      } else {
         ServerLevel level = server.overworld();
         WorldBorder border = level.getWorldBorder();
         BlockPos rough = new BlockPos(x, 80, z);
         if (border.isWithinBounds(rough) && border.isWithinBounds(rough.offset(16, 0, 16)) && border.isWithinBounds(rough.offset(-16, 0, -16))) {
            int y = level.getHeight(Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            if (y >= 65 && y <= 300) {
               BlockPos feet = new BlockPos(x, y, z);
               BlockPos floor = feet.below();
               BlockState ground = level.getBlockState(floor);
               if (ground.getFluidState().isEmpty() && ground.isFaceSturdy(level, floor, Direction.UP) && !ground.is(Blocks.MAGMA_BLOCK) && !ground.is(Blocks.CACTUS) && !ground.is(Blocks.CAMPFIRE) && !ground.is(Blocks.SOUL_CAMPFIRE) && !ground.is(Blocks.POWDER_SNOW) && level.getBlockState(feet).isAir() && level.getBlockState(feet.above()).isAir()) {
                  if (Math.abs(level.getHeight(Types.MOTION_BLOCKING_NO_LEAVES, x + 2, z) - y) <= 3 && Math.abs(level.getHeight(Types.MOTION_BLOCKING_NO_LEAVES, x - 2, z) - y) <= 3 && Math.abs(level.getHeight(Types.MOTION_BLOCKING_NO_LEAVES, x, z + 2) - y) <= 3 && Math.abs(level.getHeight(Types.MOTION_BLOCKING_NO_LEAVES, x, z - 2) - y) <= 3) {
                     for(ServerPlayer other : server.getPlayerList().getPlayers()) {
                        if (!other.getUUID().equals(winner.getUUID()) && other.level() == level) {
                           PlayerRecord record = CoreRuntime.requirePlayers().get(other.getUUID());
                           if (record != null && record.participation() == Participation.ALIVE && !GulagDropPlanner.sufficientlyFar((double)x, (double)z, other.getX(), other.getZ())) {
                              return null;
                           }
                        }
                     }

                     return new GulagSession.Position("minecraft:overworld", (double)x + (double)0.5F, (double)y, (double)z + (double)0.5F, ThreadLocalRandom.current().nextFloat() * 360.0F, 0.0F);
                  } else {
                     return null;
                  }
               } else {
                  return null;
               }
            } else {
               return null;
            }
         } else {
            return null;
         }
      }
   }

   private static GulagSession.Position findSafeDrop(ServerPlayer winner) {
      ServerLevel overworld = server.overworld();
      WorldBorder border = overworld.getWorldBorder();
      double cx = border.getCenterX();
      double cz = border.getCenterZ();
      double diameter = border.getSize();

      for(int i = 0; i < 48; ++i) {
         GulagDropPlanner.Candidate c;
         try {
            c = GulagDropPlanner.sample(cx, cz, diameter, ThreadLocalRandom.current());
         } catch (IllegalStateException var19) {
            break;
         }

         int x = c.x();
         int z = c.z();
         BlockPos check = new BlockPos(x, 80, z);
         if (border.isWithinBounds(check) && border.isWithinBounds(check.offset(16, 0, 16)) && border.isWithinBounds(check.offset(-16, 0, -16))) {
            boolean tooClose = false;

            for(ServerPlayer other : server.getPlayerList().getPlayers()) {
               if (!other.getUUID().equals(winner.getUUID()) && other.level() == overworld) {
                  PlayerRecord rec = CoreRuntime.requirePlayers().get(other.getUUID());
                  if (rec != null && rec.participation() == Participation.ALIVE && !GulagDropPlanner.sufficientlyFar((double)x, (double)z, other.getX(), other.getZ())) {
                     tooClose = true;
                     break;
                  }
               }
            }

            if (!tooClose) {
               int y = overworld.getHeight(Types.MOTION_BLOCKING_NO_LEAVES, x, z);
               if (y >= 65 && y <= 300) {
                  BlockPos feet = new BlockPos(x, y, z);
                  BlockPos floor = feet.below();
                  BlockState ground = overworld.getBlockState(floor);
                  if (ground.getFluidState().isEmpty() && ground.isFaceSturdy(overworld, floor, Direction.UP) && !ground.is(Blocks.MAGMA_BLOCK) && !ground.is(Blocks.CACTUS) && !ground.is(Blocks.CAMPFIRE) && !ground.is(Blocks.SOUL_CAMPFIRE) && !ground.is(Blocks.POWDER_SNOW) && overworld.getBlockState(feet).isAir() && overworld.getBlockState(feet.above()).isAir() && Math.abs(overworld.getHeight(Types.MOTION_BLOCKING_NO_LEAVES, x + 3, z) - y) <= 3 && Math.abs(overworld.getHeight(Types.MOTION_BLOCKING_NO_LEAVES, x - 3, z) - y) <= 3 && Math.abs(overworld.getHeight(Types.MOTION_BLOCKING_NO_LEAVES, x, z + 3) - y) <= 3 && Math.abs(overworld.getHeight(Types.MOTION_BLOCKING_NO_LEAVES, x, z - 3) - y) <= 3) {
                     return new GulagSession.Position("minecraft:overworld", (double)x + (double)0.5F, (double)y, (double)z + (double)0.5F, ThreadLocalRandom.current().nextFloat() * 360.0F, 0.0F);
                  }
               }
            }
         }
      }

      throw new IllegalStateException("No safe random drop found in 48 tries; winner is still eliminated. Check border and terrain, then retry /msgulag return. No unsafe fallback used.");
   }

   static boolean cancelArenaDamage(ServerPlayer victim, ServerPlayer attacker, boolean validDirectMelee) {
      try {
         EventState state = CoreApi.state();
         if (state.phase() != Phase.LIVE && state.phase() != Phase.PAUSED) {
            return false;
         } else {
            GulagSession s = current();
            GulagMatches.Match match = s.activeFor(victim.getUUID());
            if (match != null) {
               UUID opponent = match.a().equals(victim.getUUID()) ? match.b() : match.a();
               if (attacker != null && validDirectMelee && opponent.equals(attacker.getUUID()) && victim.gameMode.getGameModeForPlayer() == GameType.ADVENTURE && attacker.gameMode.getGameModeForPlayer() == GameType.ADVENTURE && insideArena((GulagSession.Arena)s.arenas().get(match.arena()), victim, attacker)) {
                  GulagSession.HitResult hit = s.hit(match.id(), attacker.getUUID(), victim.getUUID(), System.currentTimeMillis(), Instant.now().getEpochSecond());
                  if (hit.accepted()) {
                     save(hit.next());
                     int var10001 = hit.aHits();
                     attacker.sendSystemMessage(Component.literal("[Gulag] Score " + var10001 + " - " + hit.bHits() + (hit.finished() ? " | YOU WON" : " | First to 3")));
                     var10001 = hit.aHits();
                     victim.sendSystemMessage(Component.literal("[Gulag] Score " + var10001 + " - " + hit.bHits() + (hit.finished() ? " | Match over" : " | First to 3")));
                     if (hit.finished()) {
                        MinecraftSundayCore.LOGGER.info("Gulag match {} winner {}. Staff: /msgulag return {}", new Object[]{match.id(), attacker.getName().getString(), attacker.getName().getString()});
                        server.execute(() -> {
                           UUID loser = match.a().equals(attacker.getUUID()) ? match.b() : match.a();
                           spectatorRouteIfOnline(loser);

                           try {
                              ServerPlayer winner = server.getPlayerList().getPlayer(attacker.getUUID());
                              if (winner != null) {
                                 returnWinner(winner);
                              }
                           } catch (Exception ex) {
                              MinecraftSundayCore.LOGGER.error("Automatic Gulag winner return failed; staff may retry /msgulag return {}", attacker.getName().getString(), ex);
                              spectatorRouteIfOnline(attacker.getUUID());
                           }

                        });
                     }
                  }
               }

               return true;
            } else {
               return attacker != null && s.activeFor(attacker.getUUID()) != null;
            }
         }
      } catch (RuntimeException | IOException ex) {
         MinecraftSundayCore.LOGGER.error("Gulag hit recording failed. Cancelling damage to protect player state", ex);
         return session != null && session.activeFor(victim.getUUID()) != null;
      }
   }

   static boolean activeDuelist(ServerPlayer attacker) {
      try {
         if (attacker == null) {
            return false;
         } else {
            Phase phase = CoreApi.state().phase();
            return (phase == Phase.LIVE || phase == Phase.PAUSED) && current().activeFor(attacker.getUUID()) != null;
         }
      } catch (RuntimeException | IOException var2) {
         return session != null && session.activeFor(attacker.getUUID()) != null;
      }
   }

   private static boolean insideArena(GulagSession.Arena arena, ServerPlayer victim, ServerPlayer attacker) {
      if (arena != null && arena.a() != null && arena.b() != null) {
         return inside(victim, arena) && inside(attacker, arena);
      } else {
         return false;
      }
   }

   private static boolean inside(ServerPlayer player, GulagSession.Arena arena) {
      GulagSession.Position a = arena.a();
      GulagSession.Position b = arena.b();
      if (!player.level().dimension().identifier().toString().equals(a.dimension())) {
         return false;
      } else {
         return player.position().distanceToSqr(a.x(), a.y(), a.z()) <= (double)900.0F || player.position().distanceToSqr(b.x(), b.y(), b.z()) <= (double)900.0F;
      }
   }

   private static void requireEmptyInventory(ServerPlayer p) {
      if (!p.getInventory().isEmpty()) {
         throw new IllegalStateException("Gulag kit not issued: " + p.getName().getString() + " carries items (keepInventory?); staff must safely reconcile inventory before fighting");
      }
   }

   private static void stage(ServerPlayer p, GulagSession.Position spawn) {
      teleport(p, spawn);
      p.setGameMode(GameType.ADVENTURE);
      p.setHealth(p.getMaxHealth());
      if (p.getInventory().isEmpty()) {
         p.getInventory().add(new ItemStack(Items.STONE_SWORD));
         p.getInventory().add(new ItemStack(Items.COOKED_BEEF, 6));
      }

      p.sendSystemMessage(Component.literal("[Gulag] First to THREE melee hits wins (750ms cooldown). Stone sword + 6 steak kit. Damage is nonlethal; winner keeps the kit in Overworld."));
   }

   private static void validateDestination(GulagSession.Position pos) {
      ResourceKey<Level> key = ResourceKey.create(Registries.DIMENSION, Identifier.parse(pos.dimension()));
      if (server.getLevel(key) == null) {
         throw new IllegalStateException("Arena dimension not loaded: " + pos.dimension());
      }
   }

   private static void teleport(ServerPlayer player, GulagSession.Position pos) {
      ResourceKey<Level> key = ResourceKey.create(Registries.DIMENSION, Identifier.parse(pos.dimension()));
      ServerLevel level = server.getLevel(key);
      if (level == null) {
         throw new IllegalStateException("Dimension unavailable: " + pos.dimension());
      } else if (!player.teleportTo(level, pos.x(), pos.y(), pos.z(), Set.of(), pos.yaw(), pos.pitch(), true)) {
         throw new IllegalStateException("Teleport failed for " + player.getName().getString());
      }
   }

   private static ServerPlayer online(UUID id) {
      ServerPlayer p = server.getPlayerList().getPlayer(id);
      if (p != null && !p.isDeadOrDying()) {
         return p;
      } else {
         throw new IllegalStateException("player offline or still dead: " + String.valueOf(id));
      }
   }
}
