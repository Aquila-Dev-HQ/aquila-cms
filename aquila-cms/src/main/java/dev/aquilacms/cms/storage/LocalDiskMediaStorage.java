package dev.aquilacms.cms.storage;

import dev.aquilacms.cms.service.CmsNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.UUID;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;

/** Keeps files flat in one directory, named by random UUID so a client can never choose a path. */
public class LocalDiskMediaStorage implements MediaStorage {

    private final Path root;

    /** Makes sure the directory exists, creating it and its parents; an {@code UncheckedIOException} when it can't. */
    public LocalDiskMediaStorage(Path root) {
        this.root = root.toAbsolutePath().normalize();
        try {
            Files.createDirectories(this.root);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot create media storage directory " + this.root, e);
        }
    }

    /** Refuses an extension that is not 1 to 10 lower-case letters or digits, so the stored name is a plain name. */
    @Override
    public String store(InputStream in, String extension) {
        if (extension == null || !extension.matches("[a-z0-9]{1,10}")) {
            throw new IllegalArgumentException("bad extension: " + extension);
        }
        String name = UUID.randomUUID() + "." + extension;
        try {
            Files.copy(in, resolve(name), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot store media file " + name, e);
        }
        return name;
    }

    @Override
    public Resource load(String storedPath) {
        Path file = resolve(storedPath);
        if (!Files.isRegularFile(file)) {
            throw new CmsNotFoundException("media file is missing");
        }
        return new FileSystemResource(file);
    }

    @Override
    public void delete(String storedPath) {
        try {
            Files.deleteIfExists(resolve(storedPath));
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot delete media file " + storedPath, e);
        }
    }

    /** Resolves under the root and refuses anything whose normalised form escapes it ("../x", absolute paths). */
    private Path resolve(String storedPath) {
        Path p = root.resolve(storedPath).normalize();
        if (!p.startsWith(root) || p.equals(root)) {
            throw new IllegalArgumentException("path escapes the media root: " + storedPath);
        }
        return p;
    }
}
