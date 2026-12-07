package dev.blinci.mcsunday.core;

import java.util.function.Consumer;

public final class CoreApi {
   private CoreApi() {
   }

   public static EventState state() {
      return CoreRuntime.requireState();
   }

   public static void onTransition(Consumer<EventEngine.Transition> listener) {
      CoreRuntime.addListener(listener);
   }
}
