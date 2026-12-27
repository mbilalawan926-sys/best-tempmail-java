package com.besttempmail;

import java.util.Map;

/** One link found in a message. */
public class Link extends Model {
    public Link(Map<String, Object> raw) {
        super(raw);
    }

    public String getUrl() {
        return strOrEmpty("url");
    }

    /** The real destination when the URL is a click tracker. */
    public String getUnwrappedUrl() {
        return str("unwrapped_url");
    }

    public String getText() {
        return strOrEmpty("text");
    }

    /** {@code action}, {@code unsubscribe}, {@code social}, {@code legal}, {@code tracking}, {@code view_in_browser} or {@code other}. */
    public String getType() {
        return strOrEmpty("type");
    }

    public long getScore() {
        return lng("score");
    }

    /** The real target: the unwrapped URL when the link goes through a click tracker, otherwise the URL itself. */
    public String getDestination() {
        return getUnwrappedUrl() == null || getUnwrappedUrl().isEmpty() ? getUrl() : getUnwrappedUrl();
    }
}
