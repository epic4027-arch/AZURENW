package dev.azurenw;

import io.papermc.paper.event.player.AsyncChatEvent;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.entity.Player;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

public final class PunishListener implements Listener {

    private final AzureNW plugin;
    private volatile Set<String> blockedCommands = Set.of();

    public PunishListener(AzureNW plugin) {
        this.plugin = plugin;
        reload();
    }

    public void reload() {
        Set<String> set = new HashSet<>();
        for (String entry : plugin.getConfig().getStringList("muted-blocked-commands")) {
            String name = entry.trim().toLowerCase(Locale.ROOT);
            if (name.startsWith("/")) {
                name = name.substring(1);
            }
            if (!name.isEmpty()) {
                set.add(name);
            }
        }
        this.blockedCommands = Set.copyOf(set);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPreLogin(AsyncPlayerPreLoginEvent event) {
        Punishment ban = plugin.getManager().getActive(Punishment.Type.BAN, event.getUniqueId());
        if (ban == null) {
            return;
        }
        event.disallow(AsyncPlayerPreLoginEvent.Result.KICK_BANNED, plugin.getMessages().banScreen(ban));
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onChat(AsyncChatEvent event) {
        Player player = event.getPlayer();
        Punishment mute = plugin.getManager().getActive(Punishment.Type.MUTE, player.getUniqueId());
        if (mute == null) {
            return;
        }
        event.setCancelled(true);
        player.sendMessage(plugin.getMessages().get("muted-notice", plugin.getMessages().resolver(mute)));
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent event) {
        String raw = event.getMessage();
        if (raw.length() < 2 || raw.charAt(0) != '/') {
            return;
        }
        String label = raw.substring(1).split("\\s+", 2)[0].toLowerCase(Locale.ROOT);
        int colon = label.indexOf(':');
        if (colon >= 0) {
            label = label.substring(colon + 1);
        }
        if (!blockedCommands.contains(label)) {
            return;
        }
        Player player = event.getPlayer();
        Punishment mute = plugin.getManager().getActive(Punishment.Type.MUTE, player.getUniqueId());
        if (mute == null) {
            return;
        }
        event.setCancelled(true);
        player.sendMessage(plugin.getMessages().get("muted-notice", plugin.getMessages().resolver(mute)));
    }
}
