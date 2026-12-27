package com.besttempmail;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Base for response objects. Each keeps the raw JSON, so a field the server
 * adds later is reachable through {@link #raw()} before this library knows it.
 */
public abstract class Model {
    private final Map<String, Object> raw;

    protected Model(Map<String, Object> raw) {
        this.raw = raw == null ? Collections.emptyMap() : Collections.unmodifiableMap(raw);
    }

    /** The JSON object as the server sent it. */
    public Map<String, Object> raw() {
        return raw;
    }

    protected String str(String key) {
        Object v = raw.get(key);
        return v == null ? null : v.toString();
    }

    protected String strOrEmpty(String key) {
        String v = str(key);
        return v == null ? "" : v;
    }

    protected long lng(String key) {
        Object v = raw.get(key);
        return v instanceof Number ? ((Number) v).longValue() : 0L;
    }

    protected boolean bool(String key) {
        return Boolean.TRUE.equals(raw.get(key));
    }

    protected Instant time(String key) {
        return parseTime(str(key));
    }

    @SuppressWarnings("unchecked")
    protected <T> List<T> list(String key, Function<Map<String, Object>, T> make) {
        Object v = raw.get(key);
        if (!(v instanceof List)) return Collections.emptyList();
        List<T> out = new ArrayList<>();
        for (Object o : (List<Object>) v) {
            if (o instanceof Map) out.add(make.apply((Map<String, Object>) o));
        }
        return Collections.unmodifiableList(out);
    }

    @SuppressWarnings("unchecked")
    protected Map<String, Object> obj(String key) {
        Object v = raw.get(key);
        return v instanceof Map ? (Map<String, Object>) v : null;
    }

    private static final DateTimeFormatter SPACE_FORM = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    /**
     * Parses the two timestamp formats this API uses.
     *
     * <p>Message dates arrive as RFC 3339 ({@code 2026-07-04T20:01:00.000Z}).
     * Inbox {@code created_at} and {@code expires_at} arrive as
     * {@code 2026-11-17 14:03:38}, with a space and no zone. That second form is
     * UTC, verified rather than assumed: an inbox created at 19:03:38 Pakistan
     * time (UTC+5) reported 14:03:38. Reading it as local time would put every
     * expiry five hours out.
     *
     * @return the instant, or null for null or an empty string
     */
    public static Instant parseTime(String text) {
        if (text == null || text.trim().isEmpty()) return null;
        String t = text.trim();
        try {
            if (t.length() == 19 && t.charAt(10) == ' ') {
                return LocalDateTime.parse(t, SPACE_FORM).toInstant(ZoneOffset.UTC);
            }
            return java.time.OffsetDateTime.parse(t).toInstant();
        } catch (DateTimeParseException e) {
            throw new TempMailException("cannot parse time \"" + t + "\"");
        }
    }

    @Override
    public String toString() {
        return getClass().getSimpleName() + raw;
    }
}
