package com.besttempmail;

import java.time.Instant;
import java.util.Map;

/** A message as it appears in a listing: headers only, no body. */
public class MessageSummary extends Model {
    public MessageSummary(Map<String, Object> raw) {
        super(raw);
    }

    public String getId() {
        return str("id");
    }

    public String getFrom() {
        return strOrEmpty("from");
    }

    public String getSubject() {
        return strOrEmpty("subject");
    }

    /** The To header as received. */
    public String getTo() {
        return strOrEmpty("to");
    }

    /** The message's own Date header, not the time it was received. */
    public Instant getDate() {
        return time("date");
    }

    public boolean hasAttachments() {
        return bool("has_attachments");
    }
}
