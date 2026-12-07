package dev.blinci.mcsunday.core;

import java.util.random.RandomGenerator;

public final class GulagDropPlanner {
   public static final double DEFAULT_RADIUS = (double)1000.0F;
   public static final double DEFAULT_MIN_RADIUS = (double)250.0F;
   public static final double BORDER_MARGIN = (double)24.0F;
   public static final double PLAYER_CLEARANCE = (double)100.0F;
   public static final int MAX_ATTEMPTS = 48;

   private GulagDropPlanner() {
   }

   public static double maxRadius(double borderDiameter) {
      if (!Double.isFinite(borderDiameter)) {
         throw new IllegalArgumentException("bad border diameter");
      } else {
         return Math.min((double)1000.0F, borderDiameter / (double)2.0F - (double)24.0F);
      }
   }

   public static Candidate sample(double centerX, double centerZ, double borderDiameter, RandomGenerator rng) {
      double max = maxRadius(borderDiameter);
      if (max < (double)16.0F) {
         throw new IllegalStateException("Storm too small for safe random revivals");
      } else {
         double min = Math.min((double)250.0F, Math.max((double)0.0F, max * 0.35));
         double theta = rng.nextDouble() * Math.PI * (double)2.0F;
         double r = Math.sqrt(min * min + rng.nextDouble() * (max * max - min * min));
         return new Candidate((int)Math.floor(centerX + Math.cos(theta) * r), (int)Math.floor(centerZ + Math.sin(theta) * r));
      }
   }

   public static boolean sufficientlyFar(double x, double z, double otherX, double otherZ) {
      double dx = x - otherX;
      double dz = z - otherZ;
      return dx * dx + dz * dz >= (double)10000.0F;
   }

   public static record Candidate(int x, int z) {
   }
}
