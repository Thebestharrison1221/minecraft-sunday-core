package dev.blinci.mcsunday.core;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.TreeMap;

public final class GulagExitPool {
   public static final int CAPACITY = 10;
   private final TreeMap<Integer, Exit> slots;
   private final int nextSlot;

   public GulagExitPool(Map<Integer, Exit> slots, int nextSlot) {
      if (slots != null && slots.size() <= 10 && nextSlot >= 1 && nextSlot <= 10) {
         this.slots = new TreeMap();

         for(Map.Entry<Integer, Exit> entry : slots.entrySet()) {
            if ((Integer)entry.getKey() < 1 || (Integer)entry.getKey() > 10 || entry.getValue() == null || Math.abs((long)((Exit)entry.getValue()).x()) > 29000000L || Math.abs((long)((Exit)entry.getValue()).z()) > 29000000L) {
               throw new IllegalArgumentException("invalid exit slot or coordinate");
            }

            this.slots.put((Integer)entry.getKey(), (Exit)entry.getValue());
         }

         this.nextSlot = nextSlot;
      } else {
         throw new IllegalArgumentException("invalid exit pool");
      }
   }

   public static GulagExitPool empty() {
      return new GulagExitPool(Map.of(), 1);
   }

   public Map<Integer, Exit> slots() {
      return Map.copyOf(this.slots);
   }

   public int nextSlot() {
      return this.nextSlot;
   }

   public GulagExitPool add(Exit exit) {
      for(int n = 1; n <= 10; ++n) {
         if (!this.slots.containsKey(n)) {
            TreeMap<Integer, Exit> newer = new TreeMap(this.slots);
            newer.put(n, exit);
            return new GulagExitPool(newer, this.nextSlot);
         }
      }

      throw new IllegalStateException("all 10 safe exit slots filled; remove one first");
   }

   public GulagExitPool remove(int slot) {
      if (!this.slots.containsKey(slot)) {
         throw new IllegalArgumentException("exit slot does not exist: " + slot);
      } else {
         TreeMap<Integer, Exit> newer = new TreeMap(this.slots);
         newer.remove(slot);
         return new GulagExitPool(newer, this.nextSlot);
      }
   }

   public List<Integer> rotation() {
      List<Integer> result = new ArrayList();

      for(int i = 0; i < 10; ++i) {
         int n = (this.nextSlot - 1 + i) % 10 + 1;
         if (this.slots.containsKey(n)) {
            result.add(n);
         }
      }

      return result;
   }

   public GulagExitPool used(int slot) {
      if (!this.slots.containsKey(slot)) {
         throw new IllegalArgumentException("unknown exit slot");
      } else {
         return new GulagExitPool(this.slots, slot % 10 + 1);
      }
   }

   public static GulagExitPool load(Path path) throws IOException {
      if (!Files.exists(path, new LinkOption[0])) {
         return empty();
      } else {
         Properties props = new Properties();
         InputStream in = Files.newInputStream(path);

         try {
            props.load(in);
         } catch (Throwable var10) {
            if (in != null) {
               try {
                  in.close();
               } catch (Throwable var8) {
                  var10.addSuppressed(var8);
               }
            }

            throw var10;
         }

         if (in != null) {
            in.close();
         }

         try {
            if (!"1".equals(props.getProperty("schema"))) {
               throw new IllegalArgumentException("exit pool schema");
            } else {
               int next = Integer.parseInt(props.getProperty("next", "1"));
               TreeMap<Integer, Exit> exits = new TreeMap();

               for(String key : props.stringPropertyNames()) {
                  if (!key.equals("schema") && !key.equals("next")) {
                     if (!key.matches("exit\\.(?:[1-9]|10)")) {
                        throw new IllegalArgumentException("unknown key " + key);
                     }

                     int id = Integer.parseInt(key.substring(5));
                     String[] xz = props.getProperty(key).split(",", -1);
                     if (xz.length != 2) {
                        throw new IllegalArgumentException("invalid coordinates");
                     }

                     exits.put(id, new Exit(Integer.parseInt(xz[0]), Integer.parseInt(xz[1])));
                  }
               }

               return new GulagExitPool(exits, next);
            }
         } catch (RuntimeException ex) {
            throw new IOException("Corrupt Gulag exit configuration; do not delete without backup", ex);
         }
      }
   }

   public static void save(Path path, GulagExitPool pool) throws IOException {
      Files.createDirectories(path.toAbsolutePath().getParent());
      Properties props = new Properties();
      props.setProperty("schema", "1");
      props.setProperty("next", Integer.toString(pool.nextSlot));
      pool.slots.forEach((slot, pos) -> {
         String var10001 = "exit." + slot;
         int var10002 = pos.x();
         props.setProperty(var10001, var10002 + "," + pos.z());
      });
      Path tmp = Files.createTempFile(path.toAbsolutePath().getParent(), "gulag-exits-", ".tmp");

      try {
         OutputStream out = Files.newOutputStream(tmp);

         try {
            props.store(out, "Minecraft Sunday rotating Gulag exits (Overworld X,Z)");
         } catch (Throwable var14) {
            if (out != null) {
               try {
                  out.close();
               } catch (Throwable var12) {
                  var14.addSuppressed(var12);
               }
            }

            throw var14;
         }

         if (out != null) {
            out.close();
         }

         try {
            Files.move(tmp, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
         } catch (AtomicMoveNotSupportedException ex) {
            throw new IOException("Atomic exit pool save unavailable", ex);
         }
      } finally {
         Files.deleteIfExists(tmp);
      }

   }

   public static record Exit(int x, int z) {
   }
}
