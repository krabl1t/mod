package dev.smartmending;

import com.google.gson.GsonBuilder;
import dev.smartmending.core.*;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import java.nio.file.*;

public class SmartMendingClient implements ClientModInitializer {
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("smartmending.json");
    private static Settings settings = new Settings();
    private Session session;
    private boolean openConfig;

    @Override
    public void onInitializeClient() {
        load();
        session = new Session(new MinecraftPort(), settings);
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (openConfig) { openConfig = false; client.setScreen(new ConfigScreen(settings)); }
            if (client.player == null || client.world == null || client.interactionManager == null) return;
            if (!client.player.isAlive()) session.reset();
            else session.tick();
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> session.reset());
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, access) ->
                dispatcher.register(ClientCommandManager.literal("smartmending").executes(ctx -> {
                    openConfig = true; // opened next tick, after chat closes
                    return 1;
                })));
    }

    private static void load() {
        try {
            if (Files.exists(FILE)) {
                Settings s = new GsonBuilder().create().fromJson(Files.readString(FILE), Settings.class);
                if (s != null) settings = s;
                if (settings.priority == null) settings.priority = Settings.Priority.DAMAGE_LOST;
            }
        } catch (Exception e) { System.err.println("[SmartMending] bad config: " + e); }
    }

    static void save() {
        try { Files.writeString(FILE, new GsonBuilder().setPrettyPrinting().create().toJson(settings)); }
        catch (Exception e) { System.err.println("[SmartMending] cannot save config: " + e); }
    }
}
