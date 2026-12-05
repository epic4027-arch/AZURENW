package dev.azurenw;

import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** Handles /ban /unban /mute /unmute /punish. */
public final class PunishCommand implements TabExecutor {

    private static final List<String> DURATION_HINTS = List.of("perm", "30m", "1h", "1d", "7d", "30d");
    private static final int HISTORY_LIMIT = 10;

    private record Target(UUID uuid, String name, Player online) {
    }

    private final AzureNW plugin;

    public PunishCommand(AzureNW plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {
        switch (command.getName().toLowerCase(Locale.ROOT)) {
            case "ban" -> create(sender, Punishment.Type.BAN, args);
            case "mute" -> create(sender, Punishment.Type.MUTE, args);
            case "unban" -> revoke(sender, Punishment.Type.BAN, args);
            case "unmute" -> revoke(sender, Punishment.Type.MUTE, args);
            case "punish" -> admin(sender, args);
            default -> {
                return false;
            }
        }
        return true;
    }

    // ---------------------------------------------------------------- ban / mute

    private void create(CommandSender sender, Punishment.Type type, String[] args) {
        Messages messages = plugin.getMessages();
        boolean ban = type == Punishment.Type.BAN;

        if (args.length < 1) {
            sender.sendMessage(messages.get(ban ? "usage-ban" : "usage-mute"));
            return;
        }
        Target target = resolve(args[0]);
        if (target == null) {
            sender.sendMessage(messages.get("player-not-found", Placeholder.unparsed("player", args[0])));
            return;
        }
        if (sender instanceof Player self && self.getUniqueId().equals(target.uuid())) {
            sender.sendMessage(messages.get("cannot-punish-self"));
            return;
        }
        if (target.online() != null && target.online().hasPermission("azurenw.exempt")) {
            sender.sendMessage(messages.get("player-exempt", Placeholder.unparsed("player", target.name())));
            return;
        }

        long duration = -1L;
        int reasonStart = 1;
        if (args.length >= 2) {
            String token = args[1].toLowerCase(Locale.ROOT);
            if (token.equals("perm") || token.equals("permanent")) {
                reasonStart = 2;
            } else if (!token.isEmpty() && Character.isDigit(token.charAt(0))) {
                Long parsed = DurationParser.parse(token);
                if (parsed == null) {
                    // Starts with a digit but is not a valid duration: refuse instead of silently going permanent.
                    sender.sendMessage(messages.get("invalid-duration"));
                    return;
                }
                duration = parsed;
                reasonStart = 2;
            }
        }

        String reason = args.length > reasonStart
                ? String.join(" ", Arrays.copyOfRange(args, reasonStart, args.length)).trim()
                : "";
        if (reason.isEmpty()) {
            reason = plugin.getConfig().getString("default-reason", "No reason specified");
        }
        int maxLength = Math.max(10, plugin.getConfig().getInt("max-reason-length", 200));
        if (reason.length() > maxLength) {
            reason = reason.substring(0, maxLength);
        }

        String staff = staffName(sender);
        Punishment p = plugin.getManager().create(type, target.uuid(), target.name(), staff, reason, duration);
        if (p == null) {
            sender.sendMessage(messages.get(ban ? "already-banned" : "already-muted",
                    Placeholder.unparsed("player", target.name())));
            return;
        }

        Player online = target.online();
        if (online != null) {
            if (ban) {
                online.kick(messages.banScreen(p));
            } else {
                online.sendMessage(messages.get("mute-received", messages.resolver(p)));
            }
        }
        messages.notifyStaff(sender, messages.get(ban ? "ban-broadcast" : "mute-broadcast", messages.resolver(p)));
        plugin.getWebhook().send(WebhookService.Action.PUNISH, p);
    }

    // ------------------------------------------------------------ unban / unmute

    private void revoke(CommandSender sender, Punishment.Type type, String[] args) {
        Messages messages = plugin.getMessages();
        boolean ban = type == Punishment.Type.BAN;

        if (args.length < 1) {
            sender.sendMessage(messages.get(ban ? "usage-unban" : "usage-unmute"));
            return;
        }
        Target target = resolve(args[0]);
        if (target == null) {
            sender.sendMessage(messages.get("player-not-found", Placeholder.unparsed("player", args[0])));
            return;
        }
        Punishment p = plugin.getManager().remove(type, target.uuid(), staffName(sender));
        if (p == null) {
            sender.sendMessage(messages.get(ban ? "not-banned" : "not-muted",
                    Placeholder.unparsed("player", target.name())));
            return;
        }
        if (!ban && target.online() != null) {
            target.online().sendMessage(messages.get("unmute-received", messages.resolver(p)));
        }
        messages.notifyStaff(sender, messages.get(ban ? "unban-broadcast" : "unmute-broadcast", messages.resolver(p)));
        plugin.getWebhook().send(WebhookService.Action.REVOKE, p);
    }

    // ------------------------------------------------------------------- /punish

    private void admin(CommandSender sender, String[] args) {
        Messages messages = plugin.getMessages();
        if (args.length == 0) {
            sender.sendMessage(messages.get("usage-punish"));
            return;
        }
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "reload" -> {
                if (!sender.hasPermission("azurenw.reload")) {
                    sender.sendMessage(messages.get("no-permission"));
                    return;
                }
                plugin.reloadAll();
                sender.sendMessage(plugin.getMessages().get("reloaded"));
            }
            case "history" -> history(sender, args);
            default -> sender.sendMessage(messages.get("usage-punish"));
        }
    }

    private void history(CommandSender sender, String[] args) {
        Messages messages = plugin.getMessages();
        if (!sender.hasPermission("azurenw.history")) {
            sender.sendMessage(messages.get("no-permission"));
            return;
        }
        if (args.length < 2) {
            sender.sendMessage(messages.get("usage-punish"));
            return;
        }
        Target target = resolve(args[1]);
        if (target == null) {
            sender.sendMessage(messages.get("player-not-found", Placeholder.unparsed("player", args[1])));
            return;
        }
        List<Punishment> list = plugin.getManager().history(target.uuid());
        if (list.isEmpty()) {
            sender.sendMessage(messages.get("history-empty", Placeholder.unparsed("player", target.name())));
            return;
        }
        sender.sendMessage(messages.get("history-header", Placeholder.unparsed("player", target.name())));
        int shown = Math.min(HISTORY_LIMIT, list.size());
        for (int i = 0; i < shown; i++) {
            sender.sendMessage(messages.get("history-line", messages.resolver(list.get(i))));
        }
    }

    // ------------------------------------------------------------------- helpers

    private static String staffName(CommandSender sender) {
        return sender instanceof Player ? sender.getName() : "Console";
    }

    /** Resolves a name without blocking on Mojang: online players, the server cache, then our own records. */
    private Target resolve(String name) {
        Player online = Bukkit.getPlayerExact(name);
        if (online != null) {
            return new Target(online.getUniqueId(), online.getName(), online);
        }
        OfflinePlayer cached = Bukkit.getOfflinePlayerIfCached(name);
        if (cached != null) {
            String cachedName = cached.getName() != null ? cached.getName() : name;
            return new Target(cached.getUniqueId(), cachedName, null);
        }
        Punishment known = plugin.getManager().findLatestByName(name);
        if (known != null) {
            return new Target(known.getTarget(), known.getTargetName(), null);
        }
        return null;
    }

    // ------------------------------------------------------------- tab completion

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command,
                                      @NotNull String alias, @NotNull String[] args) {
        String current = args[args.length - 1].toLowerCase(Locale.ROOT);
        List<String> options = List.of();

        switch (command.getName().toLowerCase(Locale.ROOT)) {
            case "ban", "mute" -> {
                if (args.length == 1) {
                    options = onlineNames();
                } else if (args.length == 2) {
                    options = DURATION_HINTS;
                }
            }
            case "unban" -> {
                if (args.length == 1) {
                    options = plugin.getManager().activeNames(Punishment.Type.BAN);
                }
            }
            case "unmute" -> {
                if (args.length == 1) {
                    options = plugin.getManager().activeNames(Punishment.Type.MUTE);
                }
            }
            case "punish" -> {
                if (args.length == 1) {
                    options = List.of("history", "reload");
                } else if (args.length == 2 && args[0].equalsIgnoreCase("history")) {
                    options = onlineNames();
                }
            }
            default -> {
            }
        }
        return options.stream()
                .filter(option -> option.toLowerCase(Locale.ROOT).startsWith(current))
                .toList();
    }

    private static List<String> onlineNames() {
        List<String> names = new ArrayList<>();
        for (Player player : Bukkit.getOnlinePlayers()) {
            names.add(player.getName());
        }
        return names;
    }
              }
