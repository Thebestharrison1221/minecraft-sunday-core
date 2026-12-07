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
import java.util.Objects;
import java.util.Properties;

public final class DirectorStore {
   private final Path path;

   public DirectorStore(Path path) {
      this.path = path;
   }

   public DirectorTimeline load() throws IOException {
      if (!Files.exists(this.path, new LinkOption[0])) {
         return new DirectorTimeline();
      } else {
         Properties props = new Properties();
         InputStream in = Files.newInputStream(this.path);

         try {
            props.load(in);
         } catch (Throwable var9) {
            if (in != null) {
               try {
                  in.close();
               } catch (Throwable var7) {
                  var9.addSuppressed(var7);
               }
            }

            throw var9;
         }

         if (in != null) {
            in.close();
         }

         if (!"1".equals(props.getProperty("schema"))) {
            throw new IOException("Unsupported director schema");
         } else {
            String run = props.getProperty("run", "");

            int count;
            try {
               count = Integer.parseInt(props.getProperty("count"));
            } catch (RuntimeException e) {
               throw new IOException("Invalid director count", e);
            }

            if (count >= 0 && count <= 100) {
               List<DirectorTimeline.Cue> cues = new ArrayList();

               try {
                  for(int i = 0; i < count; ++i) {
                     String k = "cue." + i + ".";
                     cues.add(new DirectorTimeline.Cue((String)Objects.requireNonNull(props.getProperty(k + "id")), Long.parseLong((String)Objects.requireNonNull(props.getProperty(k + "second"))), (String)Objects.requireNonNull(props.getProperty(k + "message")), Boolean.parseBoolean(props.getProperty(k + "fired", "false")), Boolean.parseBoolean(props.getProperty(k + "skipped", "false"))));
                  }

                  return new DirectorTimeline(run, cues);
               } catch (RuntimeException e) {
                  throw new IOException("Director save invalid; refusing to run timeline", e);
               }
            } else {
               throw new IOException("Invalid director cue count");
            }
         }
      }
   }

   public void save(DirectorTimeline state) throws IOException {
      Files.createDirectories(this.path.getParent());
      Properties props = new Properties();
      props.setProperty("schema", "1");
      props.setProperty("run", state.runId());
      props.setProperty("count", Integer.toString(state.cues().size()));
      int i = 0;

      for(DirectorTimeline.Cue c : state.cues()) {
         int var10000 = i++;
         String k = "cue." + var10000 + ".";
         props.setProperty(k + "id", c.id());
         props.setProperty(k + "second", Long.toString(c.atSecond()));
         props.setProperty(k + "message", c.message());
         props.setProperty(k + "fired", Boolean.toString(c.fired()));
         props.setProperty(k + "skipped", Boolean.toString(c.skipped()));
      }

      Path tmp = Files.createTempFile(this.path.getParent(), "director-", ".tmp");

      try {
         OutputStream out = Files.newOutputStream(tmp);

         try {
            props.store(out, "Minecraft Sunday Event Director (local only)");
         } catch (Throwable var15) {
            if (out != null) {
               try {
                  out.close();
               } catch (Throwable var13) {
                  var15.addSuppressed(var13);
               }
            }

            throw var15;
         }

         if (out != null) {
            out.close();
         }

         try {
            Files.move(tmp, this.path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
         } catch (AtomicMoveNotSupportedException var14) {
            Files.move(tmp, this.path, StandardCopyOption.REPLACE_EXISTING);
         }
      } finally {
         Files.deleteIfExists(tmp);
      }

   }
}
