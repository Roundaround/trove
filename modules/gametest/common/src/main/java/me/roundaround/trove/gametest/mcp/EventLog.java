package me.roundaround.trove.gametest.mcp;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import me.roundaround.trove.event.ClientLifecycle;
import me.roundaround.trove.event.HudMessages;
import me.roundaround.trove.mixin.ChatComponentAccessor;
import me.roundaround.trove.network.TroveNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * A ring buffer of things that happened in the game, polled by {@code poll_events} with a cursor. Chat,
 * screens, health, dimension and world changes are read once per client tick; sounds, HUD messages and
 * the mod's own Trove payloads arrive as they happen.
 */
public final class EventLog {
    private static final int CAPACITY = 2000;
    private static final int MAX_SUMMARY = 500;

    private final Deque<JsonObject> events = new ArrayDeque<>();
    private long nextSeq = 1;
    private long ticks;

    private Screen lastScreen;
    private boolean sawScreen;
    private GuiMessage lastChat;
    private float lastHealth = -1;
    private boolean wasDead;
    private String lastDimension;
    private boolean wasInWorld;

    void start() {
        ClientLifecycle.onTick(this::onTick);
        HudMessages.subscribe((kind, text) -> {
            JsonObject data = new JsonObject();
            data.add("text", Json.untrusted(text.getString()));
            this.add(kind.name().toLowerCase(Locale.ROOT), data);
        });
        TroveNetworking.tap(this::onPayload);
    }

    /** Sounds need the sound manager, which exists only once the client is up. */
    void onClientStarted(Minecraft mc) {
        mc.getSoundManager().addListener((sound, events, range, engineLoaded) -> this.onSound(sound));
    }

    public synchronized void add(String kind, JsonObject data) {
        JsonObject event = new JsonObject();
        event.addProperty("seq", this.nextSeq++);
        event.addProperty("tick", this.ticks);
        event.addProperty("kind", kind);
        for (String key : data.keySet()) {
            event.add(key, data.get(key));
        }
        this.events.addLast(event);
        while (this.events.size() > CAPACITY) {
            this.events.removeFirst();
        }
    }

    /** Events after {@code since}, oldest first, at most {@code limit}, optionally only {@code kinds}. */
    public synchronized JsonObject poll(long since, Set<String> kinds, int limit) {
        JsonArray out = new JsonArray();
        long last = since;
        boolean truncated = false;
        for (JsonObject event : this.events) {
            long seq = event.get("seq").getAsLong();
            if (seq <= since) {
                continue;
            }
            if (!kinds.isEmpty() && !kinds.contains(event.get("kind").getAsString())) {
                last = seq;
                continue;
            }
            if (out.size() >= limit) {
                truncated = true;
                break;
            }
            out.add(event);
            last = seq;
        }
        JsonObject result = new JsonObject();
        result.add("events", out);
        result.addProperty("next", last);
        result.addProperty("more", truncated);
        if (!this.events.isEmpty() && this.events.peekFirst().get("seq").getAsLong() > since + 1 && since > 0) {
            result.addProperty("dropped", true);
        }
        return result;
    }

    private void onTick() {
        Minecraft mc = Minecraft.getInstance();
        synchronized (this) {
            this.ticks++;
        }
        Screen screen = mc.gui.screen();
        if (!this.sawScreen || screen != this.lastScreen) {
            if (this.sawScreen && this.lastScreen != null) {
                JsonObject closed = new JsonObject();
                closed.addProperty("screen", this.lastScreen.getClass().getSimpleName());
                this.add("screen_closed", closed);
            }
            if (screen != null) {
                JsonObject opened = new JsonObject();
                opened.addProperty("screen", screen.getClass().getSimpleName());
                opened.addProperty("title", screen.getTitle().getString());
                this.add("screen_opened", opened);
            }
            this.lastScreen = screen;
            this.sawScreen = true;
        }

        this.pollChat(mc);

        boolean inWorld = mc.level != null && mc.player != null;
        if (inWorld != this.wasInWorld) {
            this.add(inWorld ? "world_loaded" : "disconnect", new JsonObject());
            this.wasInWorld = inWorld;
            this.lastHealth = -1;
            this.lastDimension = null;
            this.wasDead = false;
        }
        if (!inWorld) {
            return;
        }
        LocalPlayer player = mc.player;
        String dimension = mc.level.dimension().identifier().toString();
        if (this.lastDimension != null && !this.lastDimension.equals(dimension)) {
            JsonObject change = new JsonObject();
            change.addProperty("from", this.lastDimension);
            change.addProperty("to", dimension);
            this.add("dimension", change);
        }
        this.lastDimension = dimension;
        float health = player.getHealth();
        if (this.lastHealth >= 0 && health < this.lastHealth) {
            JsonObject damage = new JsonObject();
            damage.addProperty("amount", this.lastHealth - health);
            damage.addProperty("health", health);
            this.add("damage", damage);
        }
        this.lastHealth = health;
        boolean dead = player.isDeadOrDying();
        if (dead && !this.wasDead) {
            this.add("death", new JsonObject());
        }
        this.wasDead = dead;
    }

    private void pollChat(Minecraft mc) {
        List<GuiMessage> all = ((ChatComponentAccessor) mc.gui.hud.getChat()).trove$getAllMessages();
        if (all.isEmpty()) {
            this.lastChat = null;
            return;
        }
        if (all.get(0) == this.lastChat) {
            return;
        }
        List<GuiMessage> fresh = new ArrayList<>();
        for (GuiMessage message : all) {
            if (message == this.lastChat || fresh.size() >= 100) {
                break;
            }
            fresh.add(message);
        }
        this.lastChat = all.get(0);
        for (int i = fresh.size() - 1; i >= 0; i--) {
            JsonObject chat = new JsonObject();
            chat.add("text", Json.untrusted(fresh.get(i).content().getString()));
            this.add("chat", chat);
        }
    }

    private void onSound(SoundInstance sound) {
        JsonObject data = new JsonObject();
        data.addProperty("id", String.valueOf(sound.getIdentifier()));
        data.addProperty("category", sound.getSource().getName());
        data.add("pos", Json.doubles(sound.getX(), sound.getY(), sound.getZ()));
        data.addProperty("volume", sound.getVolume());
        data.addProperty("pitch", sound.getPitch());
        this.add("sound", data);
    }

    private void onPayload(TroveNetworking.PayloadDirection direction, CustomPacketPayload payload) {
        JsonObject data = new JsonObject();
        data.addProperty("direction", direction.name().toLowerCase(Locale.ROOT));
        data.addProperty("type", payload.type().id().toString());
        String summary = String.valueOf(payload);
        data.add("summary", Json.untrusted(summary.length() > MAX_SUMMARY ? summary.substring(0, MAX_SUMMARY) + "…" : summary));
        this.add("payload", data);
    }
}
