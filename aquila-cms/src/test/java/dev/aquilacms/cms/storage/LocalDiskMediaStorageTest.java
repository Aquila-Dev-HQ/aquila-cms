package dev.aquilacms.cms.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.aquilacms.cms.service.CmsNotFoundException;
import java.io.ByteArrayInputStream;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LocalDiskMediaStorageTest {

    @TempDir Path root;

    @Test
    void rejectsPathsOutsideTheRoot() {
        var storage = new LocalDiskMediaStorage(root.resolve("media"));
        assertThatThrownBy(() -> storage.load("../x")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> storage.delete("../x")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> storage.load(root.resolve("x").toString()))
                .isInstanceOf(IllegalArgumentException.class); // absolute path
        assertThatThrownBy(() -> storage.load("")).isInstanceOf(IllegalArgumentException.class); // the root itself
        assertThatThrownBy(() -> storage.delete(".")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void storesLoadsAndDeletes() throws Exception {
        var storage = new LocalDiskMediaStorage(root.resolve("media"));
        String name = storage.store(new ByteArrayInputStream(new byte[] {1, 2, 3}), "png");
        assertThat(name).matches("[0-9a-f-]{36}\\.png");
        assertThat(storage.load(name).contentLength()).isEqualTo(3);
        storage.delete(name);
        storage.delete(name); // already gone is fine
        assertThatThrownBy(() -> storage.load(name)).isInstanceOf(CmsNotFoundException.class);
    }
}
