package com.besttempmail;

import java.util.LinkedHashMap;
import java.util.Map;

/** Customises a new inbox. Every field is optional. */
public final class CreateInboxOptions {
    private String username;
    private String domain;
    private Integer lifetimeMinutes;

    public static CreateInboxOptions create() {
        return new CreateInboxOptions();
    }

    /**
     * The local part. A guessable one on a keyless inbox is readable by anyone
     * who guesses it; with a key the inbox is private to that key.
     */
    public CreateInboxOptions username(String v) { this.username = v; return this; }

    /** One domain from {@link TempMailClient#domains()}. Fetch rather than hardcode. */
    public CreateInboxOptions domain(String v) { this.domain = v; return this; }

    /**
     * Capped by the plan: 2 hours Free, 7 days Developer, 30 days Pro. Asking
     * for more does not fail; see {@link Inbox#getNote()}.
     */
    public CreateInboxOptions lifetimeMinutes(int v) { this.lifetimeMinutes = v; return this; }

    Map<String, Object> body() {
        Map<String, Object> m = new LinkedHashMap<>();
        if (username != null && !username.isEmpty()) m.put("username", username);
        if (domain != null && !domain.isEmpty()) m.put("domain", domain);
        if (lifetimeMinutes != null) m.put("lifetime_minutes", lifetimeMinutes);
        return m;
    }
}
