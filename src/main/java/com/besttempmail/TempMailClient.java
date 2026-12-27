package com.besttempmail;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ProxySelector;
import java.net.URI;
import java.net.URLDecoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Talks to the best-tempmail API. Create one and share it: it is thread-safe and
 * reuses connections.
 *
 * <pre>{@code
 * TempMailClient client = TempMailClient.builder()
 *     .apiKey(System.getenv("BTM_API_KEY"))
 *     .build();
 *
 * try (TestInbox inbox = client.testInbox()) {
 *     signUp(inbox.getAddress());
 *     String code = client.waitForCode(inbox.getAddress(),
 *         WaitOptions.create().filter(ListOptions.create().subject("verify")));
 * }
 * }</pre>
 */
public final class TempMailClient {
    public static final String DEFAULT_BASE_URL = "https://api.best-tempmail.com/v1";
    public static final String VERSION = "1.0.1";
    public static final int MAX_BULK_INBOXES = 50;

    // The server caps one long poll at 55 seconds; asking for 50 leaves room.
    private static final long MAX_SERVER_WAIT = 50;
    // Gap between polls when a filter is set and the long poll cannot be used.
    private static final long FILTERED_POLL_MILLIS = 2000;
    /** A 429 inside a wait with no Retry-After pauses this long. */
    private static final Duration DEFAULT_BACKOFF = Duration.ofSeconds(5);
    /** A longer Retry-After is a real limit (the free daily cap, say) and is thrown. */
    private static final Duration MAX_BACKOFF = Duration.ofSeconds(30);

    private final String apiKey;
    private final String baseUrl;
    private final Duration requestTimeout;
    private final HttpClient http;

    private TempMailClient(Builder b) {
        this.apiKey = b.apiKey == null || b.apiKey.isEmpty() ? null : b.apiKey;
        this.baseUrl = b.baseUrl.replaceAll("/+$", "");
        this.requestTimeout = b.requestTimeout;
        HttpClient.Builder hb = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(15))
                .followRedirects(HttpClient.Redirect.NORMAL);
        if (b.proxy != null) hb.proxy(ProxySelector.of(b.proxy));
        this.http = hb.build();
    }

    public static Builder builder() {
        return new Builder();
    }

    /** A client for the production API with the given key. */
    public static TempMailClient create(String apiKey) {
        return builder().apiKey(apiKey).build();
    }

    /** Builds a {@link TempMailClient}. */
    public static final class Builder {
        private String apiKey;
        private String baseUrl = DEFAULT_BASE_URL;
        private Duration requestTimeout = Duration.ofSeconds(90);
        private InetSocketAddress proxy;

        /**
         * Sent as {@code x-api-key}. Without one the free tier applies: 3 inboxes
         * per day per IP, and code and link extraction answer 402. On a CI runner
         * that per-IP quota is usually spent by someone else, so pass a key from
         * the environment.
         */
        public Builder apiKey(String v) { apiKey = v; return this; }

        /** Points at another host, for testing against a mock. */
        public Builder baseUrl(String v) { baseUrl = v; return this; }

        /**
         * Time allowed for one HTTP request. Keep it above 55 seconds, the longest
         * a single long poll holds the connection, or a wait is cut off mid-poll
         * and looks like a network fault.
         */
        public Builder requestTimeout(Duration v) { requestTimeout = v; return this; }

        /** Sends every request through an HTTP proxy. */
        public Builder proxy(String host, int port) { proxy = new InetSocketAddress(host, port); return this; }

        public TempMailClient build() { return new TempMailClient(this); }
    }

    /** The key never appears here: test runners print objects when something fails. */
    @Override
    public String toString() {
        return "TempMailClient(" + baseUrl + ", key=" + (apiKey == null ? "none" : "set") + ")";
    }

    // ----------------------------------------------------------------- inboxes

    public Inbox createInbox() {
        return createInbox(CreateInboxOptions.create());
    }

    public Inbox createInbox(CreateInboxOptions options) {
        Map<String, Object> body = options == null ? Collections.emptyMap() : options.body();
        Inbox inbox = new Inbox(call("POST", "/inboxes", null, body.isEmpty() ? null : body));
        if (inbox.getAddress() == null || inbox.getAddress().isEmpty()) {
            throw new TempMailException("inbox created but the response carried no address");
        }
        return inbox;
    }

    /** Creates up to 50 inboxes in one call. Paid plans; each costs one request of quota. */
    public BulkResult createInboxes(int count) {
        return createInboxes(count, null, null);
    }

    public BulkResult createInboxes(int count, String domain, Integer lifetimeMinutes) {
        if (count < 1 || count > MAX_BULK_INBOXES) {
            throw new IllegalArgumentException("count must be between 1 and " + MAX_BULK_INBOXES + ", got " + count);
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("count", count);
        if (domain != null && !domain.isEmpty()) body.put("domain", domain);
        if (lifetimeMinutes != null) body.put("lifetime_minutes", lifetimeMinutes);
        return new BulkResult(call("POST", "/inboxes/bulk", null, body));
    }

    public InboxInfo inbox(String address) {
        return new InboxInfo(call("GET", "/inboxes/" + esc(address), null, null));
    }

    /**
     * Deletes an inbox and its messages. Deleting one that has already expired or
     * been deleted is not an error, so this is safe in cleanup code.
     */
    public void deleteInbox(String address) {
        try {
            call("DELETE", "/inboxes/" + esc(address), null, null);
        } catch (ApiException e) {
            if (!e.isNotFound()) throw e;
        }
    }

    /** Creates an inbox that deletes itself when closed. Use with try-with-resources. */
    public TestInbox testInbox() {
        return testInbox(CreateInboxOptions.create());
    }

    public TestInbox testInbox(CreateInboxOptions options) {
        return new TestInbox(this, createInbox(options));
    }

    /** Domains inboxes can be created on. Fetch rather than hardcode: it changes. */
    public List<String> domains() {
        Object v = call("GET", "/domains", null, null).get("domains");
        List<String> out = new ArrayList<>();
        if (v instanceof List) for (Object o : (List<?>) v) out.add(String.valueOf(o));
        return out;
    }

    // ---------------------------------------------------------------- messages

    public MessageList listMessages(String address) {
        return listMessages(address, ListOptions.create());
    }

    /** Lists messages as summaries, without bodies. */
    public MessageList listMessages(String address, ListOptions options) {
        Map<String, String> q = options == null ? Collections.emptyMap() : options.toQuery();
        return new MessageList(call("GET", "/inboxes/" + esc(address) + "/messages", q, null));
    }

    /** One full message, body and attachment metadata included. */
    @SuppressWarnings("unchecked")
    public Message message(String address, String id) {
        Object m = call("GET", "/inboxes/" + esc(address) + "/messages/" + esc(id), null, null).get("message");
        if (!(m instanceof Map)) throw new TempMailException("the response carried no message");
        return new Message((Map<String, Object>) m);
    }

    /**
     * The verification code in a message. Paid plans. When nothing scores highly
     * enough, the code is null: data, not an error.
     */
    public Otp otp(String address, String id) {
        return new Otp(call("GET", "/inboxes/" + esc(address) + "/messages/" + esc(id) + "/otp", null, null));
    }

    /** Every link in a message, and the one it wants clicked. Paid plans. */
    public Links links(String address, String id) {
        return new Links(call("GET", "/inboxes/" + esc(address) + "/messages/" + esc(id) + "/links", null, null));
    }

    /** Downloads an attachment's bytes by index. */
    public AttachmentFile attachment(String address, String id, int index) {
        if (index < 0) throw new IllegalArgumentException("attachment index must not be negative, got " + index);
        HttpResponse<byte[]> res = send("GET",
                "/inboxes/" + esc(address) + "/messages/" + esc(id) + "/attachments/" + index, null, null);
        Optional<String> cd = res.headers().firstValue("content-disposition");
        return new AttachmentFile(cd.map(TempMailClient::filenameFrom).orElse(null),
                res.headers().firstValue("content-type").orElse(null), res.body());
    }

    /**
     * Downloads an attachment you already have the metadata for. Checks the plan
     * first, so a refusal names the file and the plan instead of arriving as a
     * bare 402 after a round trip.
     */
    public AttachmentFile downloadAttachment(String address, String messageId, Attachment attachment) {
        if (!attachment.isDownloadable()) {
            String plan = attachment.getRequiresPlan() == null || attachment.getRequiresPlan().isEmpty()
                    ? "a higher" : attachment.getRequiresPlan();
            throw new TempMailException("\"" + attachment.getFilename() + "\" is not downloadable on this plan (needs " + plan + ")");
        }
        return attachment(address, messageId, attachment.getIndex());
    }

    // ------------------------------------------------------------------- waits

    public MessageSummary waitForMessage(String address) {
        return waitForMessage(address, WaitOptions.create());
    }

    /**
     * Waits for a message and returns its summary, or throws
     * {@link NoMessageException}.
     *
     * <p>It looks at what is ALREADY in the inbox before waiting. The long-poll
     * endpoint signals mail arriving and cannot see a message that landed before
     * the call; in a test the email often beats the next line of code.
     *
     * <p>With a filter it polls the listing instead of long-polling, because the
     * long poll cannot filter. The timeout is the caller's, honoured across as
     * many 55-second polls as it takes.
     */
    public MessageSummary waitForMessage(String address, WaitOptions options) {
        WaitOptions o = options == null ? WaitOptions.create() : options;
        long started = System.nanoTime();
        long deadline = started + o.getTimeout().toNanos();
        ListOptions list = o.getFilter().copy();
        list.forceLimit(1);
        Map<String, String> q = list.toQuery();
        String path = "/inboxes/" + esc(address) + "/messages";

        try {
            List<MessageSummary> first = new MessageList(call("GET", path, q, null)).getMessages();
            if (!first.isEmpty()) return first.get(0);
        } catch (ApiException e) {
            pauseIfBusy(e, deadline);
        }

        boolean filtered = list.isFiltering();
        while (true) {
            long left = deadline - System.nanoTime();
            if (left <= 0) break;
            try {
                if (filtered) {
                    sleep(Math.min(FILTERED_POLL_MILLIS, Math.max(1, left / 1_000_000)));
                    List<MessageSummary> page = new MessageList(call("GET", path, q, null)).getMessages();
                    if (!page.isEmpty()) return page.get(0);
                } else {
                    long secs = Math.max(1, Math.min(MAX_SERVER_WAIT, (left + 999_999_999L) / 1_000_000_000L));
                    MessageSummary m = waitOnce(address, secs);
                    if (m != null) return m;
                }
            } catch (ApiException e) {
                pauseIfBusy(e, deadline);
            }
        }
        double waited = (System.nanoTime() - started) / 1e9;
        throw new NoMessageException(String.format("no matching message arrived at %s within %.1fs", address, waited));
    }

    /**
     * A short 429 (too many waits open on one key, normal when tests run in
     * parallel) means "try again in a moment", not "give up": this pauses for
     * its Retry-After, within the deadline, and returns. Anything else, and a
     * Retry-After over 30 seconds (a real limit), is rethrown.
     */
    private static void pauseIfBusy(ApiException e, long deadline) {
        if (e.getStatus() != 429) throw e;
        Duration pause = e.getRetryAfter() != null ? e.getRetryAfter() : DEFAULT_BACKOFF;
        if (pause.compareTo(MAX_BACKOFF) > 0) throw e;
        long left = (deadline - System.nanoTime()) / 1_000_000;
        if (left > 0) sleep(Math.min(left, pause.toMillis()));
    }

    /**
     * The long-poll endpoint on its own: one request, at most 55 seconds. It does
     * NOT see mail that arrived before the call and cannot filter. Prefer
     * {@link #waitForMessage(String, WaitOptions)}.
     */
    public MessageSummary waitRaw(String address, Duration timeout) {
        long secs = Math.max(1, Math.min(55, timeout.getSeconds()));
        MessageSummary m = waitOnce(address, secs);
        if (m == null) throw new NoMessageException("no message arrived at " + address + " within " + secs + "s");
        return m;
    }

    public Otp waitForOtp(String address, WaitOptions options) {
        return otp(address, waitForMessage(address, options).getId());
    }

    public String waitForCode(String address) {
        return waitForCode(address, WaitOptions.create());
    }

    /**
     * Waits for a message and returns its code. Throws
     * {@link ExtractionException} if the mail came but held no code, rather than
     * returning an empty string your test would type into the form.
     */
    public String waitForCode(String address, WaitOptions options) {
        Otp otp = waitForOtp(address, options);
        if (otp.getCode() != null && !otp.getCode().isEmpty()) return otp.getCode();
        throw new ExtractionException("message " + otp.getMessageId()
                + " arrived but no verification code could be extracted from it (confidence \""
                + otp.getConfidence() + "\")", otp.getMessageId(), otp.getConfidence());
    }

    public Links waitForLinks(String address, WaitOptions options) {
        return links(address, waitForMessage(address, options).getId());
    }

    /**
     * Waits for a message and returns the one link it wants clicked, or throws
     * {@link ExtractionException}: following the wrong link fails a test in a way
     * that is very hard to trace.
     */
    public String waitForActionUrl(String address, WaitOptions options) {
        Links l = waitForLinks(address, options);
        if (l.getActionUrl() != null && !l.getActionUrl().isEmpty()) return l.getActionUrl();
        throw new ExtractionException("message " + l.getMessageId()
                + " arrived but no clear call-to-action link was found in it (confidence \""
                + l.getConfidence() + "\")", l.getMessageId(), l.getConfidence());
    }

    // ----------------------------------------------------------------- account

    /** Plan, quota and subscription. Works without a key too. */
    public Usage usage() { return new Usage(call("GET", "/usage", null, null)); }
    public Map<String, Object> stats() { return call("GET", "/stats", null, null); }
    public Map<String, Object> health() { return call("GET", "/health", null, null); }

    // ---------------------------------------------------------------- webhooks

    /**
     * Registers a URL to receive mail as it arrives. Paid plans. The returned
     * map's {@code secret} is shown exactly once: store it.
     */
    public Map<String, Object> registerWebhook(String url) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("url", url);
        return call("POST", "/webhooks", null, body);
    }

    public Map<String, Object> webhook() { return call("GET", "/webhooks", null, null); }

    /** Stops deliveries. Not an error when none is registered. */
    public void deleteWebhook() {
        try {
            call("DELETE", "/webhooks", null, null);
        } catch (ApiException e) {
            if (!e.isNotFound()) throw e;
        }
    }

    // ---------------------------------------------------------------- plumbing

    @SuppressWarnings("unchecked")
    private MessageSummary waitOnce(String address, long secs) {
        Map<String, String> q = new LinkedHashMap<>();
        q.put("timeout", Long.toString(secs));
        Map<String, Object> out = call("GET", "/inboxes/" + esc(address) + "/wait", q, null);
        if (Boolean.TRUE.equals(out.get("timed_out")) || !(out.get("message") instanceof Map)) return null;
        return new MessageSummary((Map<String, Object>) out.get("message"));
    }

    private Map<String, Object> call(String method, String path, Map<String, String> query, Map<String, Object> body) {
        HttpResponse<byte[]> res = send(method, path, query, body);
        String text = new String(res.body(), StandardCharsets.UTF_8);
        if (text.trim().isEmpty()) return new LinkedHashMap<>();
        try {
            return Json.parseObject(text);
        } catch (IllegalArgumentException e) {
            throw new TempMailException(method + " " + path + " returned something that is not a JSON object: " + e.getMessage());
        }
    }

    private HttpResponse<byte[]> send(String method, String path, Map<String, String> query, Map<String, Object> body) {
        StringBuilder url = new StringBuilder(baseUrl).append(path);
        if (query != null && !query.isEmpty()) {
            char sep = '?';
            for (Map.Entry<String, String> e : query.entrySet()) {
                url.append(sep).append(esc(e.getKey())).append('=').append(esc(e.getValue()));
                sep = '&';
            }
        }
        HttpRequest.Builder rb = HttpRequest.newBuilder(URI.create(url.toString()))
                .timeout(requestTimeout)
                .header("Accept", "application/json")
                .header("User-Agent", "best-tempmail-java/" + VERSION);
        if (apiKey != null) rb.header("x-api-key", apiKey);
        if (body != null) {
            rb.header("Content-Type", "application/json");
            rb.method(method, HttpRequest.BodyPublishers.ofString(Json.write(body)));
        } else {
            rb.method(method, HttpRequest.BodyPublishers.noBody());
        }
        HttpResponse<byte[]> res;
        try {
            res = http.send(rb.build(), HttpResponse.BodyHandlers.ofByteArray());
        } catch (IOException e) {
            throw new TempMailException(method + " " + path + ": " + e, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new TempMailException(method + " " + path + ": interrupted", e);
        }
        if (res.statusCode() < 200 || res.statusCode() > 299) throw apiError(res);
        return res;
    }

    private static ApiException apiError(HttpResponse<byte[]> res) {
        byte[] b = res.body() == null ? new byte[0] : res.body();
        String raw = new String(b, 0, Math.min(b.length, 65536), StandardCharsets.UTF_8);
        Map<String, Object> parsed = null;
        try {
            parsed = Json.parseObject(raw);
        } catch (IllegalArgumentException ignored) {
            // not JSON: fall back to the raw text below
        }
        String message = firstString(parsed, "error", "message");
        if (message == null) {
            String t = raw.trim();
            message = t.length() > 200 ? t.substring(0, 200) + "..." : t;
        }
        String requestId = firstString(parsed, "request_id");
        if (requestId == null) requestId = res.headers().firstValue("x-request-id").orElse(null);
        Duration retry = res.headers().firstValue("retry-after")
                .filter(v -> v.trim().matches("\\d+")).map(v -> Duration.ofSeconds(Long.parseLong(v.trim()))).orElse(null);
        return new ApiException(res.statusCode(), message, requestId, firstString(parsed, "upgrade"), retry);
    }

    private static String firstString(Map<String, Object> m, String... keys) {
        if (m == null) return null;
        for (String k : keys) {
            Object v = m.get(k);
            if (v instanceof String && !((String) v).isEmpty()) return (String) v;
        }
        return null;
    }

    /** Percent-encodes everything but unreserved characters, so @ and + survive. */
    static String esc(String value) {
        StringBuilder out = new StringBuilder();
        for (byte b : value.getBytes(StandardCharsets.UTF_8)) {
            int c = b & 0xff;
            if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')
                    || c == '-' || c == '.' || c == '_' || c == '~') {
                out.append((char) c);
            } else {
                out.append('%').append(String.format("%02X", c));
            }
        }
        return out.toString();
    }

    static String filenameFrom(String disposition) {
        String lower = disposition.toLowerCase(java.util.Locale.ROOT);
        int star = lower.indexOf("filename*=utf-8''");
        if (star >= 0) {
            String v = disposition.substring(star + 17).split(";")[0].trim();
            return URLDecoder.decode(v.replace("+", "%2B"), StandardCharsets.UTF_8);
        }
        int i = lower.indexOf("filename=");
        if (i < 0) return null;
        String v = disposition.substring(i + 9).split(";")[0].trim();
        if (v.startsWith("\"") && v.endsWith("\"") && v.length() >= 2) v = v.substring(1, v.length() - 1);
        return v.isEmpty() ? null : v;
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new TempMailException("interrupted while waiting for mail", e);
        }
    }
}
