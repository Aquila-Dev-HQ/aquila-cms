package dev.aquilacms.cms.service;

/** An upload is bigger than allowed. Mapped to a 413 problem by CmsExceptionHandler. */
public class PayloadTooLargeException extends RuntimeException {

    public PayloadTooLargeException(long limitBytes) {
        super("File exceeds the upload limit of " + describe(limitBytes));
    }

    /** Human form of a byte count: "10MB", "1KB", or plain bytes when it is not a whole KB. */
    public static String describe(long bytes) {
        if (bytes > 0 && bytes % (1024 * 1024) == 0) {
            return bytes / (1024 * 1024) + "MB";
        }
        if (bytes > 0 && bytes % 1024 == 0) {
            return bytes / 1024 + "KB";
        }
        return bytes + "B";
    }
}
