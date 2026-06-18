package me.roundaround.trove.config;

import me.roundaround.trove.env.Env;
import net.minecraft.client.Minecraft;
import net.minecraft.client.server.IntegratedServer;

public enum ConnectedWorldContext {
  ANY, INTEGRATED_SERVER, DEDICATED_SERVER, NONE;

  public boolean satisfies(ConnectedWorldContext context) {
    return switch (context) {
      case ANY -> this != NONE;
      case INTEGRATED_SERVER -> this == ANY || this == INTEGRATED_SERVER;
      case DEDICATED_SERVER -> this == ANY || this == DEDICATED_SERVER;
      case NONE -> false;
    };
  }

  public boolean satisfies() {
    return this.satisfies(getCurrent());
  }

  public static boolean isSinglePlayer() {
    if (Env.current() != Env.CLIENT) {
      return false;
    }

    ConnectedWorldContext context = getCurrent();
    return context == NONE || context == INTEGRATED_SERVER;
  }

  /**
   * True when this client hosts an integrated server that has been opened to others (LAN / friends).
   * Distinguishes a published host from true single player without changing {@link #isSinglePlayer()}.
   */
  public static boolean isOpenToOthers() {
    if (Env.current() != Env.CLIENT) {
      return false;
    }

    IntegratedServer server = Minecraft.getInstance().getSingleplayerServer();
    return server != null && server.isPublished();
  }

  public static ConnectedWorldContext getCurrent() {
    if (Env.current() != Env.CLIENT) {
      return NONE;
    }

    Minecraft client = Minecraft.getInstance();
    if (client.level == null) {
      return ConnectedWorldContext.NONE;
    }

    if (client.isLocalServer()) {
      return ConnectedWorldContext.INTEGRATED_SERVER;
    }

    // In a level but not hosting a local server means we're connected to a remote one. Don't gate on
    // getCurrentServer() (its ServerData can be null on some join paths, e.g. friend invites) or a
    // connected client would fall through to NONE and read as single player.
    return ConnectedWorldContext.DEDICATED_SERVER;
  }
}
