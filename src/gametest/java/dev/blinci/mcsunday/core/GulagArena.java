package dev.blinci.mcsunday.core;

import java.util.Set;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

// a small arena inside the test area, set up the way staff do it: stand on a spot and save it
final class GulagArena {
   private GulagArena() {
   }

   static Vec3 a(GameTestHelper helper) {
      return helper.absoluteVec(new Vec3(0.5, 2, 0.5));
   }

   static Vec3 b(GameTestHelper helper) {
      return helper.absoluteVec(new Vec3(4.5, 2, 0.5));
   }

   static void setUp(GameTestHelper helper, ServerPlayer staff, String arena) {
      point(staff, arena, "a", a(helper));
      point(staff, arena, "b", b(helper));
      point(staff, arena, "exit", helper.absoluteVec(new Vec3(2.5, 2, 4.5)));
   }

   private static void point(ServerPlayer staff, String arena, String slot, Vec3 at) {
      staff.teleportTo(staff.level(), at.x, at.y, at.z, Set.of(), 0, 0, true);
      try {
         GulagRuntime.setPoint(arena, slot, staff);
      } catch (Exception e) {
         throw new AssertionError("arena point " + slot + " failed", e);
      }
   }

   static String overview() {
      try {
         return GulagRuntime.overview();
      } catch (Exception e) {
         throw new AssertionError("gulag overview failed", e);
      }
   }

   static String inspect(String name) {
      try {
         return GulagRuntime.inspect(name);
      } catch (Exception e) {
         throw new AssertionError("inspect " + name + " failed", e);
      }
   }
}
