package com.example.listeners;

import com.example.testhost.content.TestPost;
import dev.aquilacms.cms.items.ItemPublished;
import java.util.ArrayList;
import java.util.List;
import org.springframework.context.event.EventListener;

/**
 * Records every {@link ItemPublished} and can be told to throw, as a module's listener might. It is outside the test
 * host's package on purpose, so that only the test that imports it gets it.
 */
public class RecordingPublishListener {

    /** What the listener saw while it ran: the title is read then, not later from the object. */
    public record Seen(String apiId, long id, String title) {}

    private final List<Seen> seen = new ArrayList<>();
    private boolean failing;

    @EventListener
    public void on(ItemPublished event) {
        String title = event.entity() instanceof TestPost post ? post.getTitle() : null;
        seen.add(new Seen(event.type().apiId(), event.entity().getId(), title));
        if (failing) {
            throw new IllegalStateException("listener failed");
        }
    }

    public List<Seen> seen() {
        return seen;
    }

    public void failing(boolean failing) {
        this.failing = failing;
    }

    public void reset() {
        seen.clear();
        failing = false;
    }
}
