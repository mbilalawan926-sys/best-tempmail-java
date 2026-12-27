package com.besttempmail;

import java.time.Instant;
import java.util.Map;

/** An existing inbox's metadata. */
public class InboxInfo extends Model {
    public InboxInfo(Map<String, Object> raw) {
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

    public long getMessageCount() {
        return lng("message_count");
    }
}
