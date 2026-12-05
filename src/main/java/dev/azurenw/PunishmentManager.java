package dev.azurenw;

import java.io.IOException;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/** Holds all punishments in memory and keeps the storage file up to date. Thread-safe. */
public final class PunishmentManager {

    private static final String ID_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnpqrstuvwxyz23456789";
    private static final int ID_LENGTH = 8;

    private final AzureNW plugin;
    private final PunishmentStorage storage;
    private final SecureRandom random = new SecureRandom();

    private final Map<String, Punishment> all = new ConcurrentHashMap<>();
    private final Map<UUID, Punishment> activeBans = new ConcurrentHashMap<>();
    private final Map<UUID, Punishment> activeMutes = new ConcurrentHashMap<>();
    private final AtomicBoolean saveQueued = new AtomicBoolean(false);

    public PunishmentManager(AzureNW plugin, PunishmentStorage storage) {
        this.plugin = plugin;
        this.storage = storage;
    }

    public synchronized void load() {
        long now = System.currentTimeMillis();
        boolean changed = false;
        for (Punishment p : storage.load(plugin.getLogger())) {
            all.put(p.getId(), p);
            if (!p.isActive()) {
                continue;
            }
            if (p.isExpired(now)) {
                p.deactivate(Punishment.EXPIRED_MARKER, p.getExpiresAt());
                changed = true;
            } else {
                activeMap(p.getType()).put(p.getTarget(), p);
            }
        }
        if (changed) {
            saveNow();
        }
        plugin.getLogger().info("Loaded " + all.size() + " punishment record(s) ("
                + activeBans.size() + " active bans, " + activeMutes.size() + " active mutes).");
    }

    private Map<UUID, Punishment> activeMap(Punishment.Type type) {
        return type == Punishment.Type.BAN ? activeBans : activeMutes;
    }

    /** Creates a punishment. Returns null if the player already has an active one of that type. */
    public synchronized Punishment create(Punishment.Type type, UUID target, String targetName, String staff,
                                          String reason, long durationMillis) {
        long now = System.currentTimeMillis();
        Map<UUID, Punishment> map = activeMap(type);
        Punishment existing = map.get(target);
        if (existing != null) {
            if (!existing.isExpired(now)) {
                return null;
            }
            map.remove(target, existing);
            existing.deactivate(Punishment.EXPIRED_MARKER, existing.getExpiresAt());
        }
        String id;
        do {
            id = generateId();
        } while (all.containsKey(id));

        long expires = durationMillis > 0L ? now + durationMillis : -1L;
        Punishment p = new Punishment(id, type, target, targetName, staff, reason, now, expires);
        all.put(id, p);
        map.put(target, p);
        markDirty();
        return p;
    }

    /** Removes an active punishment. Returns null if there was none (or it had already expired). */
    public synchronized Punishment remove(Punishment.Type type, UUID target, String by) {
        Punishment p = activeMap(type).remove(target);
        if (p == null) {
            return null;
        }
        long now = System.currentTimeMillis();
        if (p.isExpired(now)) {
            p.deactivate(Punishment.EXPIRED_MARKER, p.getExpiresAt());
            markDirty();
            return null;
        }
        p.deactivate(by, now);
        markDirty();
        return p;
    }

    /** Returns the active, non-expired punishment of that type, or null. Safe to call from any thread. */
    public Punishment getActive(Punishment.Type type, UUID target) {
        Punishment p = activeMap(type).get(target);
        if (p == null) {
            return null;
        }
        if (p.isExpired(System.currentTimeMillis())) {
            expire(p);
            return null;
        }
        return p;
    }

    private synchronized void expire(Punishment p) {
        if (activeMap(p.getType()).remove(p.getTarget(), p)) {
            p.deactivate(Punishment.EXPIRED_MARKER, p.getExpiresAt());
            markDirty();
        }
    }

    public void sweepExpired() {
        for (Punishment.Type type : Punishment.Type.values()) {
            for (Punishment p : new ArrayList<>(activeMap(type).values())) {
                getActive(type, p.getTarget());
            }
        }
    }

    public List<Punishment> history(UUID target) {
        List<Punishment> out = new ArrayList<>();
        for (Punishment p : all.values()) {
            if (p.getTarget().equals(target)) {
                out.add(p);
            }
        }
        out.sort(Comparator.comparingLong(Punishment::getCreatedAt).reversed());
        return out;
    }

    /** Finds the most recent record for a name (used for players the server no longer has cached). */
    public Punishment findLatestByName(String name) {
        Punishment best = null;
        for (Punishment p : all.values()) {
            if (p.getTargetName().equalsIgnoreCase(name)
                    && (best == null || p.getCreatedAt() > best.getCreatedAt())) {
                best = p;
            }
        }
        return best;
    }

    public List<String> activeNames(Punishment.Type type) {
        List<String> names = new ArrayList<>();
        for (Punishment p : activeMap(type).values()) {
            names.add(p.getTargetName());
        }
        return names;
    }

    private String generateId() {
        StringBuilder sb = new StringBuilder(ID_LENGTH);
        for (int i = 0; i < ID_LENGTH; i++) {
            sb.append(ID_CHARS.charAt(random.nextInt(ID_CHARS.length())));
        }
        return sb.toString();
    }

    private void markDirty() {
        if (!plugin.isEnabled()) {
            return;
        }
        if (saveQueued.compareAndSet(false, true)) {
            try {
                plugin.getServer().getAsyncScheduler().runNow(plugin, task -> {
                    saveQueued.set(false);
                    saveNow();
                });
            } catch (RuntimeException ex) {
                saveQueued.set(false);
                plugin.getLogger().warning("Could not schedule save: " + ex.getMessage());
            }
        }
    }

    public void saveNow() {
        try {
            storage.save(all.values());
        } catch (IOException ex) {
            plugin.getLogger().severe("Failed to save punishments: " + ex.getMessage());
        }
    }
}
