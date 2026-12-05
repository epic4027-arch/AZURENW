package dev.azurenw;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.logging.Logger;

/** Persists punishments to a YAML file using atomic writes. */
public final class PunishmentStorage {

    private final Path file;

    public PunishmentStorage(Path file) {
        this.file = file;
    }

    public List<Punishment> load(Logger log) {
        List<Punishment> out = new ArrayList<>();
        if (!Files.exists(file)) {
            return out;
        }
        YamlConfiguration yaml = new YamlConfiguration();
        try {
            yaml.load(file.toFile());
        } catch (IOException | InvalidConfigurationException ex) {
            log.severe("Could not read " + file.getFileName() + ": " + ex.getMessage());
            try {
                Path backup = file.resolveSibling(file.getFileName() + ".corrupt-" + System.currentTimeMillis());
                Files.copy(file, backup, StandardCopyOption.REPLACE_EXISTING);
                log.severe("A backup of the unreadable file was saved as " + backup.getFileName());
            } catch (IOException backupEx) {
                log.severe("Could not create a backup: " + backupEx.getMessage());
            }
            return out;
        }

        ConfigurationSection root = yaml.getConfigurationSection("punishments");
        if (root == null) {
            return out;
        }
        for (String id : root.getKeys(false)) {
            ConfigurationSection s = root.getConfigurationSection(id);
            if (s == null) {
                continue;
            }
            try {
                Punishment.Type type = Punishment.Type.valueOf(s.getString("type", "").toUpperCase(Locale.ROOT));
                UUID uuid = UUID.fromString(s.getString("uuid", ""));
                out.add(new Punishment(
                        id,
                        type,
                        uuid,
                        s.getString("name", "Unknown"),
                        s.getString("staff", "Console"),
                        s.getString("reason", ""),
                        s.getLong("created", 0L),
                        s.getLong("expires", -1L),
                        s.getBoolean("active", false),
                        s.getString("removed-by"),
                        s.getLong("removed-at", 0L)));
            } catch (IllegalArgumentException ex) {
                log.warning("Skipping invalid punishment entry '" + id + "': " + ex.getMessage());
            }
        }
        return out;
    }

    public synchronized void save(Collection<Punishment> punishments) throws IOException {
        YamlConfiguration yaml = new YamlConfiguration();
        for (Punishment p : punishments) {
            String base = "punishments." + p.getId();
            yaml.set(base + ".type", p.getType().name());
            yaml.set(base + ".uuid", p.getTarget().toString());
            yaml.set(base + ".name", p.getTargetName());
            yaml.set(base + ".staff", p.getStaff());
            yaml.set(base + ".reason", p.getReason());
            yaml.set(base + ".created", p.getCreatedAt());
            yaml.set(base + ".expires", p.getExpiresAt());
            yaml.set(base + ".active", p.isActive());
            yaml.set(base + ".removed-by", p.getRemovedBy());
            yaml.set(base + ".removed-at", p.getRemovedAt());
        }
        String data = yaml.saveToString();

        Path parent = file.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
        Files.writeString(tmp, data, StandardCharsets.UTF_8);
        try {
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException ex) {
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
