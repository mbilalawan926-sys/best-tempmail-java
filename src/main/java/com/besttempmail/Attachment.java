package com.besttempmail;

import java.util.Map;

/** Attachment metadata. Visible on every plan; {@link #isDownloadable()} says whether the current key may fetch the bytes. */
public class Attachment extends Model {
    public Attachment(Map<String, Object> raw) {
        super(raw);
    }

    /** What {@link TempMailClient#attachment} takes: the server's number, not the position in the list. */
    public int getIndex() {
        return (int) lng("index");
    }

    public String getFilename() {
        return strOrEmpty("filename");
    }

    /** The content type, such as {@code application/pdf}. */
    public String getMime() {
        return strOrEmpty("mime");
    }

    /** Size in bytes. */
    public long getSize() {
        return lng("size");
    }

    public boolean isDownloadable() {
        return bool("downloadable");
    }

    /** The plan needed when not downloadable, such as {@code pro}. */
    public String getRequiresPlan() {
        return str("requires_plan");
    }
}
