package com.besttempmail;

import java.time.Instant;
import java.util.Map;

/** A newly created inbox. */
public class Inbox extends Model {
    public Inbox(Map<String, Object> raw) {
        super(raw);
    }

    public String getAddress() {
        return str("address");
    }

    public Instant getCreatedAt() {
        return time("created_at");
    }

    public Instant getExpiresAt() {
        return time("expires_at");
    }

    public long getLifetimeMinutes() {
        return lng("lifetime_minutes");
    }

    /** Set when the server could not honour the request exactly, most often a lifetime above the plan's maximum. The inbox is created at the maximum rather than failing, so this is the only warning it expires sooner. */
    public String getNote() {
        return str("note");
    }

    @Override
    public String toString() {
        return "Inbox(" + getAddress() + ")";
    }
}
