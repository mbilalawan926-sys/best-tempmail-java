package com.besttempmail;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.besttempmail.MockServer.Reply;
import com.besttempmail.MockServer.Req;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class ClientTest {
    static final String ADDR = "nepu+signup@linsal.site";
    static final String KEY = "test-key-0000";
    static final String SUMMARY = "{\"id\":\"m1\",\"from\":\"Shop <no@shop.com>\",\"subject\":\"Your code\","
            + "\"date\":\"2026-12-27T10:00:00.000Z\",\"has_attachments\":false,\"to\":\"" + ADDR + "\"}";

    MockServer server;
    TempMailClient client;

    MockServer serve(Function<Req, Reply> handler) throws Exception {
        server = new MockServer(handler);
        client = TempMailClient.builder().apiKey(KEY).baseUrl(server.url()).build();
        return server;
    }

    @AfterEach
    void stop() {
        if (server != null) server.close();
    }

    static Reply json(int status, String body) {
        return MockServer.json(status, body);
    }

    static Reply listing(String... msgs) {
        return json(200, "{\"success\":true,\"address\":\"" + ADDR + "\",\"messages\":[" + String.join(",", msgs)
                + "],\"limit\":1,\"offset\":0,\"returned\":" + msgs.length + ",\"has_more\":false,\"scanned\":"
                + msgs.length + ",\"scan_limit_reached\":false}");
    }

    static WaitOptions waitFor(double secs) {
        return WaitOptions.create().timeout(Duration.ofMillis((long) (secs * 1000)));
    }

    // ---------------------------------------------------------------- inboxes

    @Test
    void createInboxSendsNoBodyWhenNothingIsRequested() throws Exception {
        MockServer s = serve(r -> json(201, "{\"address\":\"a@b.site\",\"created_at\":\"2026-12-27 10:00:00\"}"));
        Inbox inbox = client.createInbox();
        assertEquals("a@b.site", inbox.getAddress());
        assertEquals("", s.reqs().get(0).body);
    }

    @Test
    void createInboxSendsOnlyTheFieldsThatWereSet() throws Exception {
        MockServer s = serve(r -> json(201, "{\"address\":\"a@b.site\"}"));
        client.createInbox(CreateInboxOptions.create().domain("linsal.site").lifetimeMinutes(60));
        Map<String, Object> body = s.reqs().get(0).json();
        assertEquals(2, body.size());
        assertEquals("linsal.site", body.get("domain"));
        assertEquals(60L, body.get("lifetime_minutes"));
    }

    @Test
    void createInboxThrowsWhenNoAddressComesBack() throws Exception {
        serve(r -> json(201, "{}"));
        assertThrows(TempMailException.class, () -> client.createInbox());
    }

    @Test
    void createInboxesValidatesWithoutCallingTheApi() throws Exception {
        MockServer s = serve(r -> json(200, "{}"));
        assertThrows(IllegalArgumentException.class, () -> client.createInboxes(0));
        assertThrows(IllegalArgumentException.class, () -> client.createInboxes(51));
        assertTrue(s.reqs().isEmpty());
    }

    @Test
    void createInboxes() throws Exception {
        MockServer s = serve(r -> json(200, "{\"count\":2,\"quota_charged\":2,\"inboxes\":[{\"address\":\"a@x\"},{\"address\":\"b@x\"}]}"));
        assertEquals(List.of("a@x", "b@x"), client.createInboxes(2).getAddresses());
        assertEquals("/v1/inboxes/bulk", s.reqs().get(0).path);
        assertEquals(Map.of("count", 2L), s.reqs().get(0).json());
    }

    @Test
    void deleteInboxTreatsMissingAsSuccessAndAcceptsTheLiveShape() throws Exception {
        serve(r -> json(404, "{\"error\":\"Inbox not found or expired.\"}"));
        client.deleteInbox(ADDR);
        stop();
        serve(r -> json(200, "{\"success\":true}"));
        client.deleteInbox(ADDR);
        stop();
        serve(r -> json(500, "{\"error\":\"Server error.\"}"));
        assertThrows(ApiException.class, () -> client.deleteInbox(ADDR));
    }

    @Test
    void testInboxDeletesOnCloseEvenWhenTheBodyThrows() throws Exception {
        MockServer s = serve(r -> r.method.equals("POST") ? json(201, "{\"address\":\"" + ADDR + "\"}") : json(200, "{\"success\":true}"));
        assertThrows(IllegalStateException.class, () -> {
            try (TestInbox inbox = client.testInbox()) {
                assertEquals(ADDR, inbox.getAddress());
                throw new IllegalStateException("test failed");
            }
        });
        assertEquals("DELETE", s.reqs().get(s.reqs().size() - 1).method);
    }

    @Test
    void cleanupFailureNeverHidesTheResult() throws Exception {
        serve(r -> r.method.equals("POST") ? json(201, "{\"address\":\"" + ADDR + "\"}") : json(500, "{}"));
        try (TestInbox inbox = client.testInbox()) {
            assertEquals(ADDR, inbox.getAddress());
        }
    }

    @Test
    void plusAddressedAddressSurvivesThePath() throws Exception {
        MockServer s = serve(r -> json(200, "{\"address\":\"" + ADDR + "\",\"message_count\":0}"));
        client.inbox(ADDR);
        assertEquals("/v1/inboxes/nepu%2Bsignup%40linsal.site", s.reqs().get(0).path);
    }

    // --------------------------------------------------------------- messages

    @Test
    void listMessagesSendsEveryFilter() throws Exception {
        MockServer s = serve(r -> listing());
        client.listMessages(ADDR, ListOptions.create().limit(20).offset(40).order(ListOptions.Order.OLDEST)
                .from("github").subject("verify").query("confirm").to("+signup").body("click")
                .excludeFrom("news").excludeSubject("welcome").attachmentName("invoice").attachmentType("pdf")
                .hasAttachments(false).hasCode(true).hasLink(false)
                .since(Instant.parse("2026-12-27T10:00:00.123Z")).until(Instant.parse("2026-12-28T00:00:00Z")));
        Map<String, String> q = s.reqs().get(0).query;
        String[][] expect = {{"limit", "20"}, {"offset", "40"}, {"order", "oldest"}, {"from", "github"},
            {"subject", "verify"}, {"q", "confirm"}, {"to", "+signup"}, {"body", "click"}, {"exclude_from", "news"},
            {"exclude_subject", "welcome"}, {"attachment_name", "invoice"}, {"attachment_type", "pdf"},
            {"has_attachments", "false"}, {"has_code", "true"}, {"has_link", "false"},
            {"since", "2026-12-27T10:00:00Z"}, {"until", "2026-12-28T00:00:00Z"}};
        for (String[] kv : expect) assertEquals(kv[1], q.get(kv[0]), kv[0]);
        assertEquals(expect.length, q.size());
    }

    @Test
    void listMessagesOmitsUnsetAndEmptyFilters() throws Exception {
        MockServer s = serve(r -> listing());
        client.listMessages(ADDR, ListOptions.create().subject("").from(null));
        assertTrue(s.reqs().get(0).query.isEmpty());
    }

    @Test
    void listOptionsAreValidatedImmediately() {
        assertThrows(IllegalArgumentException.class, () -> ListOptions.create().limit(0));
        assertThrows(IllegalArgumentException.class, () -> ListOptions.create().limit(201));
        assertThrows(IllegalArgumentException.class, () -> ListOptions.create().offset(5001));
        assertThrows(IllegalArgumentException.class, () -> ListOptions.create().from("x".repeat(201)));
    }

    @Test
    void listMessagesParsesPagingAndScanFields() throws Exception {
        serve(r -> json(200, "{\"messages\":[" + SUMMARY + "],\"has_more\":true,\"scanned\":250,\"scan_limit_reached\":true}"));
        MessageList list = client.listMessages(ADDR);
        assertTrue(list.hasMore());
        assertTrue(list.isScanLimitReached());
        assertEquals(250, list.getScanned());
        assertEquals(ADDR, list.getMessages().get(0).getTo());
        assertEquals(Instant.parse("2026-12-27T10:00:00Z"), list.getMessages().get(0).getDate());
    }

    @Test
    void messageReadsTheNestedObjectAndTheLiveAttachmentShape() throws Exception {
        MockServer s = serve(r -> json(200, "{\"success\":true,\"message\":{\"id\":\"m1\",\"subject\":\"x\",\"text\":\"hi\",\"html\":null,"
                + "\"attachments\":[{\"index\":0,\"filename\":\"a.pdf\",\"mime\":\"application/pdf\",\"size\":1234,"
                + "\"downloadable\":false,\"requires_plan\":\"pro\"}]}}"));
        Message msg = client.message(ADDR, "m1");
        assertEquals("/v1/inboxes/nepu%2Bsignup%40linsal.site/messages/m1", s.reqs().get(0).path);
        assertEquals("hi", msg.getText());
        assertEquals("", msg.getHtml());
        Attachment a = msg.getAttachments().get(0);
        assertEquals(0, a.getIndex());
        assertEquals("a.pdf", a.getFilename());
        assertEquals("application/pdf", a.getMime());
        assertEquals(1234, a.getSize());
        assertFalse(a.isDownloadable());
        assertEquals("pro", a.getRequiresPlan());
    }

    @Test
    void downloadAttachmentRefusesWithoutARequestWhenThePlanForbidsIt() throws Exception {
        MockServer s = serve(r -> new Reply(200, "x"));
        Attachment att = new Attachment(Json.parseObject("{\"index\":0,\"filename\":\"a.pdf\",\"downloadable\":false,\"requires_plan\":\"pro\"}"));
        TempMailException e = assertThrows(TempMailException.class, () -> client.downloadAttachment(ADDR, "m1", att));
        assertTrue(e.getMessage().contains("a.pdf") && e.getMessage().contains("pro"));
        assertTrue(s.reqs().isEmpty());
    }

    @Test
    void downloadAttachmentUsesTheServersIndexAndReadsTheFilename() throws Exception {
        MockServer s = serve(r -> new Reply(200, "%PDF-1").header("Content-Type", "application/pdf")
                .header("Content-Disposition", "attachment; filename=\"inv 1+2.pdf\""));
        Attachment att = new Attachment(Json.parseObject("{\"index\":3,\"filename\":\"x\",\"downloadable\":true}"));
        AttachmentFile f = client.downloadAttachment(ADDR, "m1", att);
        assertTrue(s.reqs().get(0).path.endsWith("/attachments/3"));
        assertEquals("inv 1+2.pdf", f.getFilename());
        assertEquals("%PDF-1", new String(f.getData(), StandardCharsets.UTF_8));
        assertEquals("résumé.pdf", TempMailClient.filenameFrom("attachment; filename*=UTF-8''r%C3%A9sum%C3%A9.pdf"));
        assertThrows(IllegalArgumentException.class, () -> client.attachment(ADDR, "m1", -1));
    }

    @Test
    void otpAndLinks() throws Exception {
        serve(r -> r.path.endsWith("/otp")
                ? json(200, "{\"message_id\":\"m1\",\"code\":\"482913\",\"confidence\":\"high\",\"candidates\":[{\"code\":\"482913\",\"score\":9}]}")
                : json(200, "{\"message_id\":\"m1\",\"action_url\":\"https://x.com/v?t=1\",\"confidence\":\"high\",\"links\":["
                        + "{\"url\":\"https://trk.com/c\",\"unwrapped_url\":\"https://x.com/v?t=1\",\"type\":\"action\"},"
                        + "{\"url\":\"https://x.com/unsub\",\"type\":\"unsubscribe\",\"unwrapped_url\":null}]}"));
        assertEquals("482913", client.otp(ADDR, "m1").getCode());
        Links l = client.links(ADDR, "m1");
        assertEquals("https://x.com/v?t=1", l.getActionLinks().get(0).getDestination());
        assertEquals(1, l.getActionLinks().size());
        assertEquals("https://x.com/unsub", l.getLinks().get(1).getDestination());
    }

    // ------------------------------------------------------------------ waits
    //
    // The mock below REFUSES to answer the long poll. A wait that only long-polls
    // cannot pass these tests, which is the bug the GitHub Action shipped with.

    MockServer refusingWait(String... msgs) throws Exception {
        return serve(r -> {
            if (r.path.endsWith("/wait")) return new Reply(500, "this mock refuses the long poll");
            if (r.path.endsWith("/otp")) return json(200, "{\"message_id\":\"m1\",\"code\":\"482913\",\"confidence\":\"high\",\"candidates\":[]}");
            return listing(msgs);
        });
    }

    @Test
    void guardTheMockReallyRefusesTheLongPoll() throws Exception {
        refusingWait(SUMMARY);
        assertThrows(ApiException.class, () -> client.waitRaw(ADDR, Duration.ofSeconds(1)));
    }

    @Test
    void waitForMessageFindsMailThatHadAlreadyArrived() throws Exception {
        MockServer s = refusingWait(SUMMARY);
        assertEquals("m1", client.waitForMessage(ADDR, waitFor(5)).getId());
        assertEquals(0, s.waited());
    }

    @Test
    void waitForCodeFindsMailThatHadAlreadyArrived() throws Exception {
        MockServer s = refusingWait(SUMMARY);
        assertEquals("482913", client.waitForCode(ADDR, waitFor(5)));
        assertEquals(0, s.waited());
    }

    @Test
    void waitForMessageLongPollsWhenTheInboxIsEmpty() throws Exception {
        MockServer s = serve(r -> r.path.endsWith("/wait") ? json(200, "{\"message\":" + SUMMARY + "}") : listing());
        assertEquals("m1", client.waitForMessage(ADDR, waitFor(5)).getId());
        Req w = s.reqs().stream().filter(r -> r.path.endsWith("/wait")).findFirst().orElseThrow();
        assertEquals("5", w.query.get("timeout"));
    }

    @Test
    void aShort429DuringAWaitPausesAndKeepsWaiting() throws Exception {
        AtomicInteger waits = new AtomicInteger();
        serve(r -> {
            if (!r.path.endsWith("/wait")) return listing();
            if (waits.incrementAndGet() == 1) {
                return json(429, "{\"error\":\"Too many concurrent wait requests.\"}").header("Retry-After", "1");
            }
            return json(200, "{\"message\":" + SUMMARY + "}");
        });
        long t = System.nanoTime();
        assertEquals("m1", client.waitForMessage(ADDR, waitFor(10)).getId());
        assertTrue(System.nanoTime() - t >= 900_000_000L, "did not pause for Retry-After");
        assertEquals(2, waits.get());
    }

    @Test
    void aLong429DuringAWaitIsThrownAtOnce() throws Exception {
        serve(r -> r.path.endsWith("/wait")
                ? json(429, "{\"error\":\"Daily limit reached.\"}").header("Retry-After", "3600")
                : listing());
        long t = System.nanoTime();
        ApiException e = assertThrows(ApiException.class, () -> client.waitForMessage(ADDR, waitFor(10)));
        assertEquals(429, e.getStatus());
        assertTrue(System.nanoTime() - t < 2_000_000_000L, "should not have waited");
    }

    @Test
    void waitForMessageNeverLongPollsWhenAFilterIsSet() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        MockServer s = serve(r -> {
            if (r.path.endsWith("/wait")) return new Reply(500, "no long poll with a filter");
            return calls.incrementAndGet() >= 2 ? listing(SUMMARY) : listing();
        });
        MessageSummary m = client.waitForMessage(ADDR, waitFor(10).filter(ListOptions.create().subject("code").hasCode(true)));
        assertEquals("m1", m.getId());
        Req last = s.reqs().get(s.reqs().size() - 1);
        assertEquals("code", last.query.get("subject"));
        assertEquals("true", last.query.get("has_code"));
        assertEquals("1", last.query.get("limit"));
        assertEquals(0, s.waited());
    }

    @Test
    void waitRejectsPagingOptions() {
        assertThrows(IllegalArgumentException.class, () -> WaitOptions.create().filter(ListOptions.create().limit(5)));
    }

    @Test
    void waitDoesNotChangeTheCallersOptions() throws Exception {
        serve(r -> listing(SUMMARY));
        ListOptions mine = ListOptions.create().subject("x");
        client.waitForMessage(ADDR, waitFor(2).filter(mine));
        assertFalse(mine.toQuery().containsKey("limit"));
    }

    @Test
    void timeoutIsHonouredAcrossSeveralLongPolls() throws Exception {
        MockServer s = serve(r -> r.path.endsWith("/wait") ? json(200, "{\"message\":null,\"timed_out\":true}") : listing());
        long started = System.nanoTime();
        assertThrows(NoMessageException.class, () -> client.waitForMessage(ADDR, waitFor(2.5)));
        assertTrue(System.nanoTime() - started >= 2_400_000_000L);
        assertTrue(s.waited() > 1);
    }

    @Test
    void filteredWaitThrowsNoMessageOnTimeout() throws Exception {
        serve(r -> listing());
        assertThrows(NoMessageException.class,
                () -> client.waitForMessage(ADDR, waitFor(1).filter(ListOptions.create().from("nobody"))));
    }

    @Test
    void waitForCodeThrowsWhenNoCodeCouldBeExtracted() throws Exception {
        serve(r -> r.path.endsWith("/otp")
                ? json(200, "{\"message_id\":\"m1\",\"code\":null,\"confidence\":\"none\",\"candidates\":[]}")
                : listing(SUMMARY));
        ExtractionException e = assertThrows(ExtractionException.class, () -> client.waitForCode(ADDR, waitFor(2)));
        assertEquals("m1", e.getMessageId());
        assertNull(client.waitForOtp(ADDR, waitFor(2)).getCode());
    }

    @Test
    void waitForActionUrlThrowsWhenNoLinkIsClear() throws Exception {
        serve(r -> r.path.endsWith("/links")
                ? json(200, "{\"message_id\":\"m1\",\"action_url\":null,\"confidence\":\"none\",\"links\":[]}")
                : listing(SUMMARY));
        assertThrows(ExtractionException.class, () -> client.waitForActionUrl(ADDR, waitFor(2)));
    }

    @Test
    void rawWaitClampsToTheServerMaximum() throws Exception {
        MockServer s = serve(r -> json(200, "{\"message\":" + SUMMARY + "}"));
        client.waitRaw(ADDR, Duration.ofSeconds(500));
        assertEquals("55", s.reqs().get(0).query.get("timeout"));
    }

    // ----------------------------------------------------------------- errors

    @Test
    void errorClassificationAndDetails() throws Exception {
        serve(r -> json(429, "{\"error\":\"Slow down.\",\"request_id\":\"req_1\",\"upgrade\":\"https://x/pricing\"}")
                .header("Retry-After", "30"));
        ApiException e = assertThrows(ApiException.class, () -> client.usage());
        assertTrue(e.isRateLimited());
        assertEquals(Duration.ofSeconds(30), e.getRetryAfter());
        assertEquals("req_1", e.getRequestId());
        assertEquals("https://x/pricing", e.getUpgrade());
        assertTrue(e.getMessage().contains("429: Slow down."));
    }

    @Test
    void eachStatusHelper() {
        assertTrue(new ApiException(401, "", null, null, null).isUnauthorized());
        assertTrue(new ApiException(402, "", null, null, null).isPaymentRequired());
        assertTrue(new ApiException(404, "", null, null, null).isNotFound());
        assertTrue(new ApiException(429, "", null, null, null).isRateLimited());
    }

    @Test
    void nonJsonErrorBodyStillProducesAUsefulMessage() throws Exception {
        serve(r -> new Reply(502, "<html>Bad Gateway</html>").header("X-Request-ID", "edge-9"));
        ApiException e = assertThrows(ApiException.class, () -> client.health());
        assertTrue(e.getMessage().contains("Bad Gateway"));
        assertEquals("edge-9", e.getRequestId());
    }

    // ---------------------------------------------------------------- the key

    @Test
    void keyIsSentAndAKeylessClientSendsNone() throws Exception {
        MockServer s = serve(r -> json(200, "{\"plan\":\"free\",\"paid\":false}"));
        client.usage();
        TempMailClient.builder().baseUrl(s.url()).build().usage();
        assertEquals(KEY, s.reqs().get(0).headers.get("x-api-key"));
        assertFalse(s.reqs().get(1).headers.containsKey("x-api-key"));
        assertTrue(s.reqs().get(0).headers.get("user-agent").startsWith("best-tempmail-java/"));
    }

    @Test
    void theKeyNeverReachesToString() throws Exception {
        serve(r -> json(200, "{}"));
        assertFalse(client.toString().contains(KEY));
    }

    // ------------------------------------------------------------- timestamps

    @Test
    void spaceTimestampsAreUtcWhateverTheLocalZone() {
        java.util.TimeZone old = java.util.TimeZone.getDefault();
        try {
            java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("Asia/Karachi"));
            Inbox inbox = new Inbox(Json.parseObject("{\"address\":\"a@b\",\"created_at\":\"2026-11-17 14:03:38\",\"expires_at\":null}"));
            assertEquals(Instant.parse("2026-11-17T14:03:38Z"), inbox.getCreatedAt());
            assertNull(inbox.getExpiresAt());
            assertEquals(Instant.parse("2026-11-17T14:03:38Z"), Model.parseTime("2026-11-17T19:03:38+05:00"));
            assertThrows(TempMailException.class, () -> Model.parseTime("yesterday"));
        } finally {
            java.util.TimeZone.setDefault(old);
        }
    }

    // ------------------------------------------------------------------- json

    @Test
    void jsonRoundTripsEscapesAndUnicode() {
        Map<String, Object> m = Json.parseObject("{\"a\":\"q\\\"u\\\\o\\u00e9\\n\",\"b\":[1,2.5,true,null],\"c\":{}}");
        assertEquals("q\"u\\oé\n", m.get("a"));
        assertEquals(List.of(1L, 2.5, true), ((List<?>) m.get("b")).subList(0, 3));
        assertEquals(m, Json.parseObject(Json.write(m)));
        assertThrows(IllegalArgumentException.class, () -> Json.parse("{\"a\":}"));
    }

    // --------------------------------------------------------------- webhooks

    static final String SECRET = "whsec_test";
    static final String BODY = "{\"event\":\"message.received\",\"timestamp\":1766829600,\"address\":\"a@b.site\",\"message\":{\"id\":\"m1\",\"subject\":\"Hi\"}}";

    static String sign(String ts, String body, String secret) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return "v1," + java.util.Base64.getEncoder().encodeToString(mac.doFinal((ts + "." + body).getBytes(StandardCharsets.UTF_8)));
    }

    static String now() {
        return Long.toString(System.currentTimeMillis() / 1000);
    }

    @Test
    void webhookAcceptsAGenuineDelivery() throws Exception {
        String ts = now();
        WebhookEvent e = Webhook.parse(SECRET, ts, sign(ts, BODY, SECRET), BODY.getBytes(StandardCharsets.UTF_8));
        assertEquals("a@b.site", e.getAddress());
        assertEquals("Hi", e.getMessage().getSubject());
    }

    @Test
    void webhookKnownSignatureComputedByNodeCrypto() {
        // crypto.createHmac("sha256", "whsec_test").update("1766829600." + BODY).digest("base64"),
        // the library the server signs with.
        WebhookEvent e = Webhook.parse(SECRET, "1766829600", "v1,EQb7/NtzC0YwoxYyuSJqowVb4/YJYDvErWCVykNThJM=",
                BODY.getBytes(StandardCharsets.UTF_8), Duration.ZERO);
        assertEquals(1766829600L, e.getTimestamp());
    }

    @Test
    void webhookRejectsTamperingWrongSecretAndMissingHeaders() throws Exception {
        String ts = now();
        String sig = sign(ts, BODY, SECRET);
        byte[] body = BODY.getBytes(StandardCharsets.UTF_8);
        assertThrows(InvalidSignatureException.class, () -> Webhook.parse(SECRET, ts, sig, BODY.replace("Hi", "Ho").getBytes(StandardCharsets.UTF_8)));
        assertThrows(InvalidSignatureException.class, () -> Webhook.parse("other", ts, sig, body));
        assertThrows(InvalidSignatureException.class, () -> Webhook.parse(SECRET, "", sig, body));
        assertThrows(IllegalArgumentException.class, () -> Webhook.parse("", ts, sig, body));
    }

    @Test
    void webhookRejectsAReplayUnlessTheCheckIsOff() throws Exception {
        String old = Long.toString(System.currentTimeMillis() / 1000 - 3600);
        String sig = sign(old, BODY, SECRET);
        byte[] body = BODY.getBytes(StandardCharsets.UTF_8);
        assertThrows(InvalidSignatureException.class, () -> Webhook.parse(SECRET, old, sig, body));
        Webhook.parse(SECRET, old, sig, body, Duration.ZERO);
    }

    @Test
    void webhookAcceptsABareSignature() throws Exception {
        String ts = now();
        Webhook.parse(SECRET, ts, sign(ts, BODY, SECRET).replace("v1,", ""), BODY.getBytes(StandardCharsets.UTF_8));
    }
}
