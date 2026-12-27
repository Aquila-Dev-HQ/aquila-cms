package dev.aquilacms.cms.repository;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.testhost.Entry;
import com.example.testhost.EntryRepository;
import com.example.testhost.TestHostApplication;
import dev.aquilacms.cms.controller.dto.ItemRequest;
import dev.aquilacms.cms.items.ItemService;
import dev.aquilacms.cms.types.CmsTypeRegistry;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * The host has its own {@code Entry} entity and {@code EntryRepository}. If the module reused those simple names the
 * context would not even start (duplicate bean "entryRepository" / duplicate JPA entity name "Entry"). The whole
 * test host carries them, so every IT proves it; this one also checks both sides actually work side by side.
 */
@SpringBootTest(classes = TestHostApplication.class)
class NameCollisionIT {

    @Autowired EntryRepository hostEntries;
    @Autowired ItemService items;
    @Autowired CmsTypeRegistry types;

    @Test
    void hostAndCmsEntriesCoexist() {
        Entry hostEntry = new Entry();
        hostEntry.setTitle("host");
        Long hostId = hostEntries.save(hostEntry).getId();

        // The CMS side: its own beans and repositories live beside the host's. The test host's TestPost/TestAuthor
        // are served by the item services, which name nothing the host's Entry or EntryRepository uses.
        long id = items.create("test-author", new ItemRequest(null, Map.of("name", "collide"))).entity().getId();

        assertThat(hostEntries.findById(hostId)).isPresent();
        assertThat(items.load(types.get("test-author"), id).entity().getId()).isEqualTo(id);
    }
}
