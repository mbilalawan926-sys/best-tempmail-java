package com.besttempmail;

/** A downloaded attachment. */
public final class AttachmentFile {
    private final String filename;
    private final String contentType;
    private final byte[] data;

    AttachmentFile(String filename, String contentType, byte[] data) {
        this.filename = filename;
        this.contentType = contentType;
        this.data = data;
    }

    /** From the Content-Disposition header, or null when the server sent none. */
    public String getFilename() { return filename; }
    public String getContentType() { return contentType; }
    public byte[] getData() { return data.clone(); }
    public int size() { return data.length; }

    @Override
    public String toString() {
        return "AttachmentFile(" + filename + ", " + data.length + " bytes)";
    }
}
