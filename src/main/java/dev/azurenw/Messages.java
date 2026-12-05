package dev.azurenw;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;

import java.time.DateTimeException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/** Builds all player-facing text from config.yml using MiniMessage. User input is always inserted unparsed. */
public final class Messages {

    private static final MiniMessage MM = MiniMessage.miniMessage();

    private final AzureNW plugin;
    private volatile DateTimeFormatter dateFormat;

    public Messages(AzureNW plugin) {
        this.plugin = plugin;
        reload();
    }

    public void reload() {
        FileConfiguration cfg = plugin.getConfig();
        ZoneId zone;
        try {
            zone = ZoneId.of(cfg.getString("timezone", "UTC"));
        } catch (DateTimeException ex) {
            plugin.getLogger().warning("Invalid 'timezone' in config.yml, using UTC.");
            zone = ZoneOffset.UTC;
        }
        DateTimeFormatter formatter;
        try {
            formatter = DateTimeFormatter.ofPattern(cfg.getString("date-format", "dd/MM/yyyy"));
        } catch (IllegalArgumentException ex) {
            plugin.getLogger().warning("Invalid 'date-format' in config.yml, using dd/MM/yyyy.");
            formatter = DateTimeFormatter.ofPattern("dd/MM/yyyy");
        }
        this.dateFormat = formatter.withZone(zone);
    }

    /** A message from the "messages" section of config.yml. */
    public Component get(String key, TagResolver... extra) {
        String raw = plugin.getConfig().getString("messages." + key);
        if (raw == null) {
            raw = "<red>Missing message: " + key;
        }
        TagResolver prefix = Placeholder.parsed("prefix", plugin.getConfig().getString("messages.prefix", ""));
        return MM.deserialize(raw, TagResolver.resolver(prefix, TagResolver.resolver(extra)));
    }

    /** All placeholders describing a punishment. */
    public TagResolver resolver(Punishment p) {
        FileConfiguration cfg = plugin.getConfig();
        long now = System.currentTimeMillis();
        String permanent = cfg.getString("permanent-label", "Permanent");
        String duration = p.isPermanent() ? permanent : DurationParser.format(p.getExpiresAt() - p.getCreatedAt());
        String timeLeft = p.isPermanent() ? permanent : DurationParser.format(p.remaining(now));
        String remover = p.getRemovedBy() == null ? "-" : p.getRemovedBy();

        return TagResolver.resolver(
                Placeholder.unparsed("player", p.getTargetName()),
                Placeholder.unparsed("staff", p.getStaff()),
                Placeholder.unparsed("remover", remover),
                Placeholder.unparsed("reason", p.getReason()),
                Placeholder.unparsed("ban_id", p.getId()),
                Placeholder.unparsed("id", p.getId()),
                Placeholder.unparsed("type", p.getType().name()),
                Placeholder.unparsed("status", p.status(now)),
                Placeholder.unparsed("date", dateFormat.format(Instant.ofEpochMilli(p.getCreatedAt()))),
                Placeholder.unparsed("duration", duration),
                Placeholder.unparsed("time_left", timeLeft),
                Placeholder.unparsed("appeal", cfg.getString("appeal-link", "")),
                Placeholder.unparsed("server", cfg.getString("server-name", "")));
    }

    /** The multi-line disconnect screen shown to banned players. */
    public Component banScreen(Punishment p) {
        String key = p.isPermanent() ? "ban-screen-permanent" : "ban-screen-temporary";
        List<String> lines = plugin.getConfig().getStringList(key);
        if (lines.isEmpty()) {
            lines = List.of("<red>You are banned.");
        }
        TagResolver r = resolver(p);
        List<Component> components = new ArrayList<>(lines.size());
        for (String line : lines) {
            components.add(MM.deserialize(line, r));
        }
        return Component.join(JoinConfiguration.newlines(), components);
    }

    /** Sends to staff with azurenw.notify, the console and the command sender (once each). */
    public void notifyStaff(CommandSender actor, Component message) {
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (online.hasPermission("azurenw.notify")) {
                online.sendMessage(message);
            }
        }
        Bukkit.getConsoleSender().sendMessage(message);
        if (actor instanceof Player player && !player.hasPermission("azurenw.notify")) {
            player.sendMessage(message);
        }
    }
}
