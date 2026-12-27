package com.besttempmail;

import java.util.List;
import java.util.Map;

/** The outcome of creating several inboxes in one call. */
public class BulkResult extends Model {
    public BulkResult(Map<String, Object> raw) {
        super(raw);
    }

    public long getCount() {
        return lng("count");
    }

    /** How many requests the batch cost: one per inbox. */
    public long getQuotaCharged() {
        return lng("quota_charged");
    }

    public List<Inbox> getInboxes() {
        return list("inboxes", Inbox::new);
    }

    /** Just the addresses, which is usually what a test fixture wants. */
    public List<String> getAddresses() {
        return getInboxes().stream().map(Inbox::getAddress).collect(java.util.stream.Collectors.toList());
    }
}
