package com.besttempmail;

import java.time.Duration;

/**
 * Options for the wait helpers: a total timeout plus the filters that decide
 * which message counts.
 *
 * <p>Setting a filter matters more than it looks. Without one the first message
 * to arrive wins, and in a real signup a welcome email often beats the
 * verification email by a second.
 */
public final class WaitOptions {
    public static final Duration DEFAULT_TIMEOUT = Duration.ofSeconds(60);

    private Duration timeout = DEFAULT_TIMEOUT;
    private ListOptions filter = new ListOptions();

    public static WaitOptions create() {
        return new WaitOptions();
    }

    /** Total time to wait, across however many requests that takes. */
    public WaitOptions timeout(Duration v) { this.timeout = v; return this; }

    /** Filters only; limit, offset and order are rejected. */
    public WaitOptions filter(ListOptions v) {
        if (v != null && v.hasPaging()) {
            throw new IllegalArgumentException("wait options take filters only, not limit, offset or order");
        }
        this.filter = v == null ? new ListOptions() : v.copy();
        return this;
    }

    Duration getTimeout() { return timeout; }
    ListOptions getFilter() { return filter; }
}
