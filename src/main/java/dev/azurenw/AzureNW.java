package dev.azurenw;

import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;
import java.util.concurrent.TimeUnit;

public final class AzureNW extends JavaPlugin {

    private PunishmentManager manager;
    private Messages messages;
    private WebhookService webhook;
    private PunishListener listener;

    @Override
    public void onEnable() {
        saveDefaultConfig();

        manager = new PunishmentManager(this, new PunishmentStorage(getDataFolder().toPath().resolve("punishments.yml")));
        manager.load();
        messages = new Messages(this);
        webhook = new WebhookService(this);
        listener = new PunishListener(this);
        getServer().getPluginManager().registerEvents(listener, this);

        PunishCommand handler = new PunishCommand(this);
        for (String name : List.of("ban", "unban", "mute", "unmute", "punish")) {
            PluginCommand command = getCommand(name);
            if (command == null) {
                getLogger().severe("Command '" + name + "' is missing from plugin.yml");
                continue;
            }
            command.setExecutor(handler);
            command.setTabCompleter(handler);
        }

        getServer().getAsyncScheduler().runAtFixedRate(this, task -> manager.sweepExpired(), 1, 1, TimeUnit.MINUTES);
        getLogger().info("AzureNW enabled.");
    }

    @Override
    public void onDisable() {
        if (manager != null) {
            manager.saveNow();
        }
    }

    public void reloadAll() {
        reloadConfig();
        messages.reload();
        listener.reload();
    }

    public PunishmentManager getManager() {
        return manager;
    }

    public Messages getMessages() {
        return messages;
    }

    public WebhookService getWebhook() {
        return webhook;
    }
}
