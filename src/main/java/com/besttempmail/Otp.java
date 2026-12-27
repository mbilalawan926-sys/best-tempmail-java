package com.besttempmail;

import java.util.List;
import java.util.Map;

/** An extracted verification code. */
public class Otp extends Model {
    public Otp(Map<String, Object> raw) {
        super(raw);
    }

    public String getMessageId() {
        return str("message_id");
    }

    /** Null when nothing scored highly enough. Check the confidence and candidates rather than trusting a low-confidence code. */
    public String getCode() {
        return str("code");
    }

    /** {@code high}, {@code medium}, {@code low} or {@code none}. */
    public String getConfidence() {
        return strOrEmpty("confidence");
    }

    /** Other numbers considered, with {@code code} and {@code score}, highest first. */
    public List<Map<String, Object>> getCandidates() {
        return list("candidates", m -> m);
    }
}
