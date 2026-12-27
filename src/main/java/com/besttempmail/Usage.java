package com.besttempmail;

import java.util.Map;

/** The caller's plan, quota and subscription. Everything else the server sends is in {@link #raw()}. */
public class Usage extends Model {
    public Usage(Map<String, Object> raw) {
        super(raw);
    }

    public String getPlan() {
        return strOrEmpty("plan");
    }

    public boolean isPaid() {
        return bool("paid");
    }

    /** limit, used, remaining, resets_in_seconds. */
    public Map<String, Object> getHourly() {
        return obj("hourly");
    }
}
