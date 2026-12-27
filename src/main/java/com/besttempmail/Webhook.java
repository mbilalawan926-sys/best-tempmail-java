package com.besttempmail;

import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.Base64;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Verifies and decodes webhook deliveries. Without this check anyone who learns
 * your webhook URL could feed your application verification codes of their
 * choosing.
 *
 * <pre>{@code
 * WebhookEvent event = Webhook.parse(secret,
 *     request.getHeader(Webhook.TIMESTAMP_HEADER),
 *     request.getHeader(Webhook.SIGNATURE_HEADER),
 *     rawBodyBytes);
 * }</pre>
 */
public final class Webhook {
    public static final String SIGNATURE_HEADER = "X-BTM-Signature";
    public static final String TIMESTAMP_HEADER = "X-BTM-Timestamp";
    /** How far a delivery's timestamp may be from now before it is a replay. */
    public static final Duration DEFAULT_TOLERANCE = Duration.ofMinutes(5);

    private Webhook() {}

    /**
     * Verifies with {@link #DEFAULT_TOLERANCE}. {@code body} MUST be the raw
     * bytes as received: re-serialising parsed JSON changes the bytes and the
     * signature will never match.
     */
    public static WebhookEvent parse(String secret, String timestamp, String signature, byte[] body) {
        return parse(secret, timestamp, signature, body, DEFAULT_TOLERANCE);
    }

    /**
     * As {@link #parse(String, String, String, byte[])} with a custom replay
     * window. {@link Duration#ZERO} skips the timestamp check, which belongs in
     * a replay test, never in production.
     */
    public static WebhookEvent parse(String secret, String timestamp, String signature, byte[] body, Duration tolerance) {
        if (secret == null || secret.isEmpty()) {
            throw new IllegalArgumentException("a signing secret is required to verify a webhook");
        }
        if (timestamp == null || timestamp.isEmpty() || signature == null || signature.isEmpty()) {
            throw new InvalidSignatureException("missing " + TIMESTAMP_HEADER + " or " + SIGNATURE_HEADER);
        }
        // "v1,<base64>"; a bare value is accepted too.
        int comma = signature.indexOf(',');
        String provided = (comma >= 0 ? signature.substring(comma + 1) : signature).trim();

        byte[] expected;
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            mac.update(timestamp.getBytes(StandardCharsets.UTF_8));
            mac.update((byte) '.');
            mac.update(body);
            expected = Base64.getEncoder().encode(mac.doFinal());
        } catch (NoSuchAlgorithmException | InvalidKeyException e) {
            throw new TempMailException("cannot compute HMAC-SHA256", e);
        }
        // Constant time, so the time taken to reject cannot reveal how much of
        // a guessed signature was right.
        if (!MessageDigest.isEqual(expected, provided.getBytes(StandardCharsets.UTF_8))) {
            throw new InvalidSignatureException("signature does not match");
        }

        if (tolerance != null && !tolerance.isZero() && !tolerance.isNegative()) {
            long secs;
            try {
                secs = Long.parseLong(timestamp.trim());
            } catch (NumberFormatException e) {
                throw new InvalidSignatureException("timestamp \"" + timestamp + "\" is not a unix time");
            }
            long age = Math.abs(System.currentTimeMillis() / 1000 - secs);
            if (age > tolerance.getSeconds()) {
                throw new InvalidSignatureException("timestamp is " + age + "s away from now, outside the "
                        + tolerance.getSeconds() + "s tolerance");
            }
        }
        try {
            return new WebhookEvent(Json.parseObject(new String(body, StandardCharsets.UTF_8)));
        } catch (IllegalArgumentException e) {
            throw new TempMailException("webhook signature verified but the payload would not decode: " + e.getMessage());
        }
    }
}
