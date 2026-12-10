package dev.blinci.mcsunday.core;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.fabricmc.fabric.api.biome.v1.ModificationPhase;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class MinecraftSundayCore implements ModInitializer {
   public static final String ID = "mcsunday_core";
   public static final Logger LOGGER = LoggerFactory.getLogger("mcsunday_core");

   public void onInitialize() {
      CoreCommands.register();
      DuoCommands.register();
      GulagCommands.register();
      DirectorCommands.register();
      CountdownShow.register();
      RestartRecovery.register();
      EmergencyPause.register();
      BugReport.register();
      Perf.register();
      BiomeModifications.create(Identifier.parse("mcsunday_core:no_end_endermen")).add(ModificationPhase.REMOVALS, BiomeSelectors.foundInTheEnd(), (context) -> context.getMobSpawnSettings().removeSpawnsOfEntityType(EntityTypes.ENDERMAN));
      ServerEntityEvents.ALLOW_LOAD.register((ServerEntityEvents.AllowLoad)(entity, level, reason, fromDisk) -> GulagRuntime.allowEntityLoad(entity, level, fromDisk));
      ServerLifecycleEvents.SERVER_STARTED.register(CoreRuntime::onServerStarted);
      ServerLifecycleEvents.SERVER_STARTED.register(DuoRuntime::onStarted);
      ServerLifecycleEvents.SERVER_STARTED.register(GulagRuntime::onStarted);
      ServerLifecycleEvents.SERVER_STARTED.register(DirectorRuntime::onStarted);
      ServerLifecycleEvents.SERVER_STARTED.register(ResetRelease::onStarted);
      CoreApi.onTransition(DirectorRuntime::onTransition);
      ServerTickEvents.END_SERVER_TICK.register((ServerTickEvents.EndTick)(server) -> {
         Perf.time("tick core", CoreRuntime::onServerTick);
         Perf.time("tick duo", DuoRuntime::onTick);
         Perf.time("tick gulag", GulagRuntime::onTick);
         Perf.time("tick director", DirectorRuntime::onTick);
      });
      ServerLifecycleEvents.SERVER_STOPPING.register((ServerLifecycleEvents.ServerStopping)(server) -> CoreRuntime.onServerStopping());
      ServerLifecycleEvents.SERVER_STOPPED.register((ServerLifecycleEvents.ServerStopped)(server) -> {
         GulagRuntime.onStopped();
         DirectorRuntime.onStopped();
         DuoRuntime.onStopped();
         ResetRelease.onStopped();
         CoreRuntime.onServerStopped();
      });
      ServerPlayerEvents.JOIN.register(p -> Perf.time("join", () -> CoreRuntime.onJoin(p)));
      ServerPlayerEvents.AFTER_RESPAWN.register((ServerPlayerEvents.AfterRespawn)(oldPlayer, newPlayer, alive) -> CoreRuntime.onRespawn(newPlayer));
      ServerPlayerEvents.LEAVE.register(p -> Perf.time("leave", () -> CoreRuntime.onLeave(p)));
      ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
         long start = System.nanoTime();
         try {
            return allowDamage(entity, source);
         } finally {
            Perf.add("damage", start);
         }
      });
      ServerLivingEntityEvents.AFTER_DEATH.register((ServerLivingEntityEvents.AfterDeath)(entity, source) -> {
         if (entity instanceof ServerPlayer player) {
            Perf.time("death", () -> CoreRuntime.onDeath(player));
         }

      });
      LOGGER.info("Minecraft Sunday Core v0.4.2 EVENT ACTIONS + END SPAWN FIX initialized.");
   }

   private static boolean allowDamage(LivingEntity entity, DamageSource source) {
      if (entity instanceof ServerPlayer && EmergencyPause.active()) {
         return false;
      }
      Entity patt0$temp = source.getEntity();
      ServerPlayer var10000;
      if (patt0$temp instanceof ServerPlayer p) {
         var10000 = p;
      } else {
         var10000 = null;
      }

      ServerPlayer responsible = var10000;
      GulagRuntime.onAggressiveAction(responsible);
      if (entity instanceof ServerPlayer victim) {
         if (GulagRuntime.hasRevivalProtection(victim)) {
            return false;
         } else {
            boolean directMelee = responsible != null && source.getDirectEntity() == responsible;
            if (GulagRuntime.cancelArenaDamage(victim, responsible, directMelee)) {
               return false;
            } else if (GulagRuntime.cancelGalleryDamage(victim, responsible)) {
               return false;
            } else if (responsible == null) {
               return true;
            } else {
               return !DuoRuntime.cancelFriendlyFire(responsible.getUUID(), victim.getUUID());
            }
         }
      } else {
         return !GulagRuntime.activeDuelist(responsible) && !GulagRuntime.isGalleryAttendee(responsible);
      }
   }
}
