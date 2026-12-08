package dev.blinci.mcsunday.core.client;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import org.lwjgl.glfw.GLFW;

/** Client half: optional for players, only admins need it. Talks to the server through the existing commands. */
public final class MinecraftSundayCoreClient implements ClientModInitializer {
   static final int LOG_LIMIT = 60;
   static final Deque<String> LOG = new ArrayDeque<>();
   static String phase = "?";

   private static final Pattern OURS = Pattern.compile("^\\[(MS Core|MS Duo|MS Gulag|Gulag|Director)\\]");
   private static final Pattern PHASE = Pattern.compile("phase=([A-Z_]+)", Pattern.CASE_INSENSITIVE);
   // lifecycle replies look like "Core PREPARED -> COUNTDOWN (rev 3)"
   private static final Pattern TRANSITION = Pattern.compile("-> ([A-Z_]+) \\(rev");
   // vanilla replies to a bad or forbidden command, so typos made through the panel are visible
   private static final Pattern VANILLA_ERROR = Pattern.compile("^(Unknown or incomplete command|Incorrect argument|Unknown command|You do not have permission|No player was found|Expected )");

   static KeyMapping openPanel;

   @Override
   public void onInitializeClient() {
      openPanel = KeyMappingHelper.registerKeyMapping(new KeyMapping(
         "key.mcsunday_core.panel", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_RIGHT_SHIFT, KeyMapping.Category.MULTIPLAYER));

      CountdownClient.register();

      ClientTickEvents.END_CLIENT_TICK.register(mc -> {
         while (openPanel.consumeClick()) {
            if (mc.gui.screen() == null && mc.player != null) {
               mc.gui.setScreen(new AdminPanelScreen());
            }
         }
      });
   }

   static boolean isError(String line) {
      return !line.startsWith("> ") && (VANILLA_ERROR.matcher(line).find() || line.contains("No changes applied")
         || line.contains("REJECTED") || line.contains("rejected") || line.contains("failed"));
   }

   public static void record(String line) {
      if (!OURS.matcher(line).find() && !line.startsWith("> ") && !VANILLA_ERROR.matcher(line).find()) {
         return;
      }
      Matcher m = PHASE.matcher(line);
      Matcher t = TRANSITION.matcher(line);
      if (m.find()) {
         phase = m.group(1);
      } else if (t.find()) {
         phase = t.group(1);
      }
      LOG.addLast(line);
      while (LOG.size() > LOG_LIMIT) {
         LOG.removeFirst();
      }
   }
}
