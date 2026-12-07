package dev.blinci.mcsunday.core;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Properties;
import java.util.UUID;
import java.util.stream.Stream;

public final class RecoveryStore {
   public static final long MAX_BYTES = 16777216L;
   public static final int MAX_SNAPSHOTS_PER_PLAYER = 12;
   private static final DateTimeFormatter DATE;
   private final Path world;
   private final Path recoveryRoot;

   public RecoveryStore(Path worldDirectory) {
      this.world = worldDirectory.toAbsolutePath().normalize();
      this.recoveryRoot = this.world.resolve("data/minecraft_sunday/recovery/snapshots");
   }

   public Snapshot capture(UUID playerId, String runId, String reason) throws IOException {
      if (!reason.isBlank() && reason.length() <= 64) {
         if (runId.length() > 100) {
            throw new IllegalArgumentException("Invalid run ID");
         } else {
            Path source = this.world.resolve("playerdata").resolve(String.valueOf(playerId) + ".dat");
            checkedRegularFile(source);
            long size = Files.size(source);
            if (size != 0L && size <= 16777216L) {
               Path dir = this.recoveryRoot.resolve(playerId.toString());
               Files.createDirectories(dir);
               if (Files.isSymbolicLink(dir)) {
                  throw new IOException("Snapshot directory is a symbolic link");
               } else {
                  Stream<Path> existing = Files.list(dir);

                  try {
                     if (existing.filter((px) -> Files.isDirectory(px, new LinkOption[]{LinkOption.NOFOLLOW_LINKS})).filter((px) -> !px.getFileName().toString().startsWith(".pending-")).count() >= 12L) {
                        throw new IOException("Snapshot limit reached for this player (12); archive old snapshots first");
                     }
                  } catch (Throwable var42) {
                     if (existing != null) {
                        try {
                           existing.close();
                        } catch (Throwable var37) {
                           var42.addSuppressed(var37);
                        }
                     }

                     throw var42;
                  }

                  if (existing != null) {
                     existing.close();
                  }

                  long usable = Files.getFileStore(dir).getUsableSpace();
                  if (usable < size + 67108864L) {
                     throw new IOException("Disk too full for safe snapshot; leave at least 64 MiB free");
                  } else {
                     Instant captureTime = Instant.now();
                     String var10000 = DATE.format(captureTime);
                     String id = var10000 + "_z" + String.format(Locale.ROOT, "%09d", captureTime.getNano()) + "_" + UUID.randomUUID().toString().substring(0, 8);
                     Path target = dir.resolve(id);
                     Path staging = Files.createTempDirectory(dir, ".pending-");

                     Snapshot ex;
                     try {
                        Path data = staging.resolve("player.dat");
                        Files.copy(source, data);
                        String hash = sha256(data);
                        Properties p = new Properties();
                        p.setProperty("schema", "1");
                        p.setProperty("uuid", playerId.toString());
                        p.setProperty("runId", runId);
                        p.setProperty("reason", reason);
                        p.setProperty("capturedEpochSeconds", Long.toString(Instant.now().getEpochSecond()));
                        p.setProperty("bytes", Long.toString(Files.size(data)));
                        p.setProperty("sha256", hash);
                        p.setProperty("id", id);
                        OutputStream stream = Files.newOutputStream(staging.resolve("manifest.properties"));

                        try {
                           p.store(stream, "Minecraft Sunday S2 playerdata recovery snapshot");
                        } catch (Throwable var40) {
                           if (stream != null) {
                              try {
                                 stream.close();
                              } catch (Throwable var36) {
                                 var40.addSuppressed(var36);
                              }
                           }

                           throw var40;
                        }

                        if (stream != null) {
                           stream.close();
                        }

                        if (!hash.equals(sha256(data))) {
                           throw new IOException("Staging checksum mismatch");
                        }

                        try {
                           Files.move(staging, target, StandardCopyOption.ATOMIC_MOVE);
                        } catch (AtomicMoveNotSupportedException var38) {
                           Files.move(staging, target);
                        }

                        ex = this.verifyFolder(target, playerId);
                     } finally {
                        if (Files.exists(staging, new LinkOption[0])) {
                           Stream<Path> paths = Files.walk(staging);

                           try {
                              paths.sorted(Comparator.reverseOrder()).forEach((path) -> {
                                 try {
                                    Files.deleteIfExists(path);
                                 } catch (IOException var2) {
                                 }

                              });
                           } catch (Throwable var39) {
                              if (paths != null) {
                                 try {
                                    paths.close();
                                 } catch (Throwable var35) {
                                    var39.addSuppressed(var35);
                                 }
                              }

                              throw var39;
                           }

                           if (paths != null) {
                              paths.close();
                           }
                        }

                     }

                     return ex;
                  }
               }
            } else {
               throw new IOException("Playerdata size outside safety bounds: " + size);
            }
         }
      } else {
         throw new IllegalArgumentException("Reason required (max 64 chars)");
      }
   }

   public Optional<Snapshot> latest(UUID playerId) throws IOException {
      Path dir = this.recoveryRoot.resolve(playerId.toString());
      if (!Files.exists(dir, new LinkOption[0])) {
         return Optional.empty();
      } else if (!Files.isDirectory(dir, new LinkOption[]{LinkOption.NOFOLLOW_LINKS})) {
         throw new IOException("Unsafe snapshot directory: " + String.valueOf(dir));
      } else {
         Stream<Path> files = Files.list(dir);

         Optional var8;
         label51: {
            try {
               Optional<Path> latest = files.filter((p) -> Files.isDirectory(p, new LinkOption[]{LinkOption.NOFOLLOW_LINKS})).filter((p) -> !p.getFileName().toString().startsWith(".pending-")).max(Comparator.comparing((p) -> p.getFileName().toString()));
               if (latest.isEmpty()) {
                  var8 = Optional.empty();
                  break label51;
               }

               var8 = Optional.of(this.verifyFolder((Path)latest.get(), playerId));
            } catch (Throwable var7) {
               if (files != null) {
                  try {
                     files.close();
                  } catch (Throwable var6) {
                     var7.addSuppressed(var6);
                  }
               }

               throw var7;
            }

            if (files != null) {
               files.close();
            }

            return var8;
         }

         if (files != null) {
            files.close();
         }

         return var8;
      }
   }

   public Snapshot verifyFolder(Path folder, UUID playerId) throws IOException {
      Path safe = folder.toAbsolutePath().normalize();
      if (safe.startsWith(this.recoveryRoot.resolve(playerId.toString())) && Files.isDirectory(safe, new LinkOption[]{LinkOption.NOFOLLOW_LINKS})) {
         Path data = safe.resolve("player.dat");
         Path manifest = safe.resolve("manifest.properties");
         checkedRegularFile(data);
         checkedRegularFile(manifest);
         Properties p = new Properties();
         InputStream stream = Files.newInputStream(manifest);

         try {
            p.load(stream);
         } catch (Throwable var13) {
            if (stream != null) {
               try {
                  stream.close();
               } catch (Throwable var11) {
                  var13.addSuppressed(var11);
               }
            }

            throw var13;
         }

         if (stream != null) {
            stream.close();
         }

         try {
            if (!"1".equals(p.getProperty("schema"))) {
               throw new IOException("Unknown recovery schema");
            } else if (!playerId.toString().equals(p.getProperty("uuid"))) {
               throw new IOException("UUID mismatch");
            } else {
               String id = p.getProperty("id", "");
               if (!safe.getFileName().toString().equals(id)) {
                  throw new IOException("Snapshot ID mismatch");
               } else {
                  long bytes = Long.parseLong(p.getProperty("bytes", "-1"));
                  if (bytes != 0L && bytes <= 16777216L && bytes == Files.size(data)) {
                     String checksum = p.getProperty("sha256", "");
                     if (!checksum.equalsIgnoreCase(sha256(data))) {
                        throw new IOException("Checksum mismatch");
                     } else {
                        return new Snapshot(id, playerId, p.getProperty("runId", ""), Long.parseLong(p.getProperty("capturedEpochSeconds", "0")), bytes, checksum, safe);
                     }
                  } else {
                     throw new IOException("Size mismatch");
                  }
               }
            }
         } catch (NumberFormatException e) {
            throw new IOException("Malformed snapshot manifest", e);
         }
      } else {
         throw new IOException("Unsafe snapshot location");
      }
   }

   public List<Snapshot> list(UUID playerId, int max) throws IOException {
      Path dir = this.recoveryRoot.resolve(playerId.toString());
      if (!Files.exists(dir, new LinkOption[0])) {
         return List.of();
      } else if (!Files.isDirectory(dir, new LinkOption[]{LinkOption.NOFOLLOW_LINKS})) {
         throw new IOException("Unsafe snapshot directory");
      } else {
         Stream<Path> files = Files.list(dir);

         List var11;
         try {
            List<Path> paths = files.filter((p) -> Files.isDirectory(p, new LinkOption[]{LinkOption.NOFOLLOW_LINKS})).filter((p) -> !p.getFileName().toString().startsWith(".pending-")).sorted(Comparator.comparing((Path p) -> p.getFileName().toString()).reversed()).limit((long)max).toList();
            ArrayList<Snapshot> result = new ArrayList();

            for(Path file : paths) {
               result.add(this.verifyFolder(file, playerId));
            }

            var11 = List.copyOf(result);
         } catch (Throwable var10) {
            if (files != null) {
               try {
                  files.close();
               } catch (Throwable var9) {
                  var10.addSuppressed(var9);
               }
            }

            throw var10;
         }

         if (files != null) {
            files.close();
         }

         return var11;
      }
   }

   private static void checkedRegularFile(Path file) throws IOException {
      if (!Files.isRegularFile(file, new LinkOption[]{LinkOption.NOFOLLOW_LINKS})) {
         throw new IOException("Not a regular file (missing or symlink): " + String.valueOf(file));
      }
   }

   private static String sha256(Path path) throws IOException {
      try {
         MessageDigest digest = MessageDigest.getInstance("SHA-256");
         InputStream in = Files.newInputStream(path);

         try {
            byte[] block = new byte[8192];

            int n;
            while((n = in.read(block)) != -1) {
               digest.update(block, 0, n);
            }
         } catch (Throwable var6) {
            if (in != null) {
               try {
                  in.close();
               } catch (Throwable var5) {
                  var6.addSuppressed(var5);
               }
            }

            throw var6;
         }

         if (in != null) {
            in.close();
         }

         return HexFormat.of().formatHex(digest.digest());
      } catch (NoSuchAlgorithmException e) {
         throw new IllegalStateException(e);
      }
   }

   static {
      DATE = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC);
   }

   public static record Snapshot(String id, UUID playerId, String runId, long capturedEpochSeconds, long bytes, String sha256, Path folder) {
   }
}
