package com.besttempmail;

import java.util.List;
import java.util.Map;

/** A full message: headers, body and attachment metadata. */
public class Message extends MessageSummary {
    public Message(Map<String, Object> raw) {
        super(raw);
    }

    public String getText() {
        return strOrEmpty("text");
    }

    public String getHtml() {
        return strOrEmpty("html");
    }

    public List<Attachment> getAttachments() {
        return list("attachments", Attachment::new);
    }
}
