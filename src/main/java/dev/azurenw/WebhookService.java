package dev.azurenw;

import org.bukkit.configuration.file.FileConfiguration;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/** Sends punishment logs to a Discord webhook asynchronously. Never logs the webhook URL. */
public final class WebhookService {

    public enum Action { PUNISH, REVOKE }

    private static final int COLOR_BAN = 0xE74C3C;
    private static final int COLOR_MUTE = 0xE67E22;
    private static final int COLOR_REVOKE = 0x2ECC71;

    private static final String[] VALID_PREFIXES = {
            "https://discord.com/api/webhooks/",
            "https://discordapp.com/api/webhooks/",
            "https://ptb.discord.com/api/webhooks/",
            "https://canary.discord.com/api/webhooks/"
    };

    private final AzureNW plugin;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final AtomicBoolean warnedInvalid = new AtomicBoolean(false);

    public WebhookService(AzureNW plugin) {
        this.plugin = plugin;
    }

    public void send(Action action, Punishment p) {
        FileConfiguration cfg = plugin.getConfig();
        if (!cfg.getBoolean("webhook.enabled", true)) {
            return;
        }
        String url = cfg.getString("webhook.url", "").trim();
        if (url.isEmpty()) {
            return;
        }
        if (!isValidWebhook(url)) {
            if (warnedInvalid.compareAndSet(false, true)) {
                plugin.getLogger().warning("webhook.url is not a Discord webhook URL (a discord.gg invite link "
                        + "cannot receive messages). Create one in Channel Settings > Integrations > Webhooks.");
            }
            return;
        }
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(10))
                    .header("Content-Type", "application/json; charset=utf-8")
                    .POST(HttpRequest.BodyPublishers.ofString(buildPayload(cfg, action, p), StandardCharsets.UTF_8))
                    .build();
            http.sendAsync(request, HttpResponse.BodyHandlers.discarding())
                    .thenAccept(response -> {
                        int status = response.statusCode();
                        if (status < 200 || status >= 300) {
                            plugin.getLogger().warning("Discord webhook returned HTTP " + status);
                        }
                    })
                    .exceptionally(ex -> {
                        plugin.getLogger().warning("Discord webhook failed: " + ex.getClass().getSimpleName());
                        return null;
                    });
        } catch (IllegalArgumentException ex) {
            plugin.getLogger().warning("webhook.url is malformed.");
        }
    }

    private static boolean isValidWebhook(String url) {
        for (String prefix : VALID_PREFIXES) {
            if (url.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    private String buildPayload(FileConfiguration cfg, Action action, Punishment p) {
        boolean ban = p.getType() == Punishment.Type.BAN;
        boolean punish = action == Action.PUNISH;

        String title;
        int color;
        if (punish) {
            title = ban ? "Player Banned" : "Player Muted";
            color = ban ? COLOR_BAN : COLOR_MUTE;
        } else {
            title = ban ? "Player Unbanned" : "Player Unmuted";
            color = COLOR_REVOKE;
        }

        String actor = punish ? p.getStaff() : (p.getRemovedBy() == null ? "Unknown" : p.getRemovedBy());
        String actorLabel = punish ? (ban ? "Banned By" : "Muted By") : (ban ? "Unbanned By" : "Unmuted By");
        String permanent = cfg.getString("permanent-label", "Permanent");

        List<String> fields = new ArrayList<>();
        fields.add(field("Player", "`" + p.getTargetName() + "`", true));
        fields.add(field(actorLabel, "`" + actor + "`", true));
        fields.add(field(punish ? "Reason" : "Original Reason", p.getReason(), false));
        if (punish) {
            fields.add(field("Duration",
                    p.isPermanent() ? permanent : DurationParser.format(p.getExpiresAt() - p.getCreatedAt()), true));
            if (!p.isPermanent()) {
                fields.add(field("Expires", "<t:" + (p.getExpiresAt() / 1000L) + ":F>", true));
            }
        }

        StringBuilder sb = new StringBuilder(512);
        sb.append('{');
        sb.append("\"username\":\"").append(escape(limit(cfg.getString("webhook.username", "AzureNW Logs"), 80))).append('"');
        String avatar = cfg.getString("webhook.avatar-url", "").trim();
        if (avatar.startsWith("https://")) {
            sb.append(",\"avatar_url\":\"").append(escape(avatar)).append('"');
        }
        sb.append(",\"allowed_mentions\":{\"parse\":[]}");
        sb.append(",\"embeds\":[{");
        sb.append("\"title\":\"").append(escape(title)).append('"');
        sb.append(",\"color\":").append(color);
        sb.append(",\"timestamp\":\"").append(Instant.now()).append('"');
        sb.append(",\"fields\":[").append(String.join(",", fields)).append(']');
        sb.append(",\"footer\":{\"text\":\"").append(escape("ID: #" + p.getId())).append("\"}");
        sb.append("}]}");
        return sb.toString();
    }

    private static String field(String name, String value, boolean inline) {
        String safeValue = value == null || value.isBlank() ? "-" : limit(value, 1000);
        return "{\"name\":\"" + escape(name) + "\",\"value\":\"" + escape(safeValue) + "\",\"inline\":" + inline + "}";
    }

    private static String limit(String s, int max) {
        if (s == null) {
            return "";
        }
        return s.length() <= max ? s : s.substring(0, max - 3) + "...";
    }

    static String escape(String s) {
        StringBuilder sb = new StringBuilder(s.length() + 8);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        return sb.toString();
    }
                        }
