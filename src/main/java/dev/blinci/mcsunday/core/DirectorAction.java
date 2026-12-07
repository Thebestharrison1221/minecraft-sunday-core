package dev.blinci.mcsunday.core;

public enum DirectorAction {
   DUO_LOCK("duo_lock"),
   DUO_UNLOCK("duo_unlock");

   private static final String PREFIX = "@msdirector_action:";
   private final String id;

   private DirectorAction(String id) {
      this.id = id;
   }

   public String id() {
      return this.id;
   }

   public String encode() {
      return "@msdirector_action:" + this.id;
   }

   public static boolean isAction(String text) {
      return text != null && text.startsWith("@msdirector_action:");
   }

   public static DirectorAction parse(String id) {
      for(DirectorAction a : values()) {
         if (a.id.equals(id)) {
            return a;
         }
      }

      throw new IllegalArgumentException("Unsupported action: " + id + " (allowed: duo_lock, duo_unlock)");
   }

   public static DirectorAction decode(String value) {
      if (!isAction(value)) {
         throw new IllegalArgumentException("Not an event action");
      } else {
         return parse(value.substring("@msdirector_action:".length()));
      }
   }

}
