package com.besttempmail;

import java.util.List;
import java.util.Map;

/** Every link in a message, and the one it wants clicked. */
public class Links extends Model {
    public Links(Map<String, Object> raw) {
        super(raw);
    }

    public String getMessageId() {
        return str("message_id");
    }

    /** The call to action, or null when none scored highly enough. */
    public String getActionUrl() {
        return str("action_url");
    }

    public String getConfidence() {
        return strOrEmpty("confidence");
    }

    public List<Link> getLinks() {
        return list("links", Link::new);
    }

    /** Only the links typed as the call to action, highest score first. */
    public List<Link> getActionLinks() {
        return getLinks().stream().filter(l -> "action".equals(l.getType())).collect(java.util.stream.Collectors.toList());
    }
}
