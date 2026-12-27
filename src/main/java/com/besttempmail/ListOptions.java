package com.besttempmail;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Filters and paging for {@link TempMailClient#listMessages}. Every setting is
 * optional and they combine with AND, on the server.
 *
 * <pre>{@code
 * ListOptions.create().from("github").hasCode(true).limit(10)
 * }</pre>
 */
public final class ListOptions {
    public static final int MAX_LIMIT = 200;
    public static final int MAX_OFFSET = 5000;

    /** Which end of the inbox a listing starts from. */
    public enum Order { NEWEST, OLDEST }

    private Integer limit;
    private Integer offset;
    private Order order;
    private final Map<String, String> filters = new LinkedHashMap<>();

    public static ListOptions create() {
        return new ListOptions();
    }

    /** A copy, so a caller's options are never changed by the library. */
    public ListOptions copy() {
        ListOptions c = new ListOptions();
        c.limit = limit;
        c.offset = offset;
        c.order = order;
        c.filters.putAll(filters);
        return c;
    }

    public ListOptions limit(int v) {
        if (v < 1 || v > MAX_LIMIT) throw new IllegalArgumentException("limit must be between 1 and " + MAX_LIMIT + ", got " + v);
        limit = v;
        return this;
    }

    public ListOptions offset(int v) {
        if (v < 0 || v > MAX_OFFSET) throw new IllegalArgumentException("offset must be between 0 and " + MAX_OFFSET + ", got " + v);
        offset = v;
        return this;
    }

    public ListOptions order(Order v) { order = v; return this; }

    private ListOptions text(String k, String v) {
        if (v == null || v.isEmpty()) filters.remove(k);
        else if (v.length() > 200) throw new IllegalArgumentException(k + " is longer than 200 characters");
        else filters.put(k, v);
        return this;
    }

    private ListOptions flag(String k, boolean v) { filters.put(k, Boolean.toString(v)); return this; }

    /** Sender contains this, case-insensitive. */
    public ListOptions from(String v) { return text("from", v); }
    /** Subject contains this. */
    public ListOptions subject(String v) { return text("subject", v); }
    /** Full text across sender, subject and decoded body. */
    public ListOptions query(String v) { return text("q", v); }
    /** To or Cc contains this. With plus-addressing, {@code +signup} finds mail sent to you+signup@... */
    public ListOptions to(String v) { return text("to", v); }
    /** Decoded body only. */
    public ListOptions body(String v) { return text("body", v); }
    public ListOptions excludeFrom(String v) { return text("exclude_from", v); }
    public ListOptions excludeSubject(String v) { return text("exclude_subject", v); }
    /** Any attachment's file name contains this. */
    public ListOptions attachmentName(String v) { return text("attachment_name", v); }
    /** Any attachment's MIME type contains this, such as {@code pdf} or {@code image/}. */
    public ListOptions attachmentType(String v) { return text("attachment_type", v); }
    public ListOptions hasAttachments(boolean v) { return flag("has_attachments", v); }
    /** Only messages that hold a verification code. Skips welcome emails. */
    public ListOptions hasCode(boolean v) { return flag("has_code", v); }
    /** Only messages with a link to click (confirm, verify, reset). */
    public ListOptions hasLink(boolean v) { return flag("has_link", v); }
    /** Message Date header at or after this. */
    public ListOptions since(Instant v) { return text("since", v == null ? null : v.truncatedTo(ChronoUnit.SECONDS).toString()); }
    /** Message Date header at or before this. */
    public ListOptions until(Instant v) { return text("until", v == null ? null : v.truncatedTo(ChronoUnit.SECONDS).toString()); }

    /** True when these options narrow the result, as opposed to only paging it. */
    public boolean isFiltering() { return !filters.isEmpty(); }

    boolean hasPaging() { return limit != null || offset != null || order != null; }

    Map<String, String> toQuery() {
        Map<String, String> q = new LinkedHashMap<>();
        if (limit != null) q.put("limit", limit.toString());
        if (offset != null) q.put("offset", offset.toString());
        if (order != null) q.put("order", order == Order.OLDEST ? "oldest" : "newest");
        q.putAll(filters);
        return q;
    }

    void forceLimit(int v) { limit = v; }
}
