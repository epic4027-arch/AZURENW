package dev.azurenw;

import java.util.UUID;

/** A single ban or mute record. Immutable except for the "active" state. */
public final class Punishment {

    public enum Type { BAN, MUTE }

    public static final String EXPIRED_MARKER = "Expired";

    private final String id;
    private final Type type;
    private final UUID target;
    private final String targetName;
    private final String staff;
    private final String reason;
    private final long createdAt;
    private final long expiresAt; // <= 0 means permanent

    private volatile boolean active;
    private volatile String removedBy;
    private volatile long removedAt;

    public Punishment(String id, Type type, UUID target, String targetName, String staff, String reason,
                      long createdAt, long expiresAt, boolean active, String removedBy, long removedAt) {
        this.id = id;
        this.type = type;
        this.target = target;
        this.targetName = targetName;
        this.staff = staff;
        this.reason = reason;
        this.createdAt = createdAt;
        this.expiresAt = expiresAt;
        this.active = active;
        this.removedBy = removedBy;
        this.removedAt = removedAt;
    }

    public Punishment(String id, Type type, UUID target, String targetName, String staff, String reason,
                      long createdAt, long expiresAt) {
        this(id, type, target, targetName, staff, reason, createdAt, expiresAt, true, null, 0L);
    }

    public String getId() { return id; }
    public Type getType() { return type; }
    public UUID getTarget() { return target; }
    public String getTargetName() { return targetName; }
    public String getStaff() { return staff; }
    public String getReason() { return reason; }
    public long getCreatedAt() { return createdAt; }
    public long getExpiresAt() { return expiresAt; }
    public boolean isActive() { return active; }
    public String getRemovedBy() { return removedBy; }
    public long getRemovedAt() { return removedAt; }

    public boolean isPermanent() {
        return expiresAt <= 0L;
    }

    public boolean isExpired(long now) {
        return !isPermanent() && now >= expiresAt;
    }

    /** Milliseconds left, or -1 for permanent punishments. */
    public long remaining(long now) {
        return isPermanent() ? -1L : Math.max(0L, expiresAt - now);
    }

    void deactivate(String by, long at) {
        this.active = false;
        this.removedBy = by;
        this.removedAt = at;
    }

    public String status(long now) {
        if (active) {
            return isExpired(now) ? "EXPIRED" : "ACTIVE";
        }
        return EXPIRED_MARKER.equals(removedBy) ? "EXPIRED" : "REVOKED";
    }
}
