package com.besttempmail;

import java.util.Map;

/** A webhook delivery's payload. */
public class WebhookEvent extends Model {
    public WebhookEvent(Map<String, Object> raw) {
        super(raw);
    }

    public String getEvent() {
        return strOrEmpty("event");
    }

    public long getTimestamp() {
        return lng("timestamp");
    }

    public String getAddress() {
        return strOrEmpty("address");
    }

    public MessageSummary getMessage() {
        return new MessageSummary(obj("message"));
    }
}
