package dev.aquilacms.cms.storage;

import java.io.InputStream;
import org.springframework.core.io.Resource;

/**
 * Where uploaded bytes live. The only implementation today is the local disk; the interface is the seam for S3 or
 * similar later. {@code Resource} is Spring's abstraction over "something readable" (a file, a classpath entry, ...).
 */
public interface MediaStorage {

    /** Stores the bytes and returns the stored name {@code UUID + "." + extension}. */
    String store(InputStream in, String extension);

    /** Loads a stored file; throws CmsNotFoundException when it is gone. */
    Resource load(String storedPath);

    /** Deletes a stored file; a file that is already gone is not an error. */
    void delete(String storedPath);
}
