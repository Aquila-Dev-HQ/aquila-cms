package dev.aquilacms.core;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.coreapp.plain.PlainApp;
import com.example.coreapp.plain.Widget;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest(classes = PlainApp.class)
class ModelIT {

    @PersistenceContext
    EntityManager em;

    @Autowired
    TransactionTemplate tx;

    @Test
    void persistSetsIdAndTimestamps() {
        Widget w = new Widget();
        w.setName("a");
        tx.executeWithoutResult(s -> em.persist(w));

        assertThat(w.getId()).isNotNull();
        assertThat(w.getCreatedAt()).isNotNull().isEqualTo(w.getUpdatedAt());
        assertThat(w.getCreatedAt().getNano() % 1000).isZero();
    }

    @Test
    void updateMovesUpdatedAt() throws Exception {
        Widget w = new Widget();
        w.setName("a");
        tx.executeWithoutResult(s -> em.persist(w));
        var created = w.getCreatedAt();
        Thread.sleep(5);

        Long id = w.getId();
        tx.executeWithoutResult(s -> {
            Widget loaded = em.find(Widget.class, id);
            loaded.setName("b");
            em.flush();
        });

        Widget reloaded = tx.execute(s -> em.find(Widget.class, id));
        assertThat(reloaded.getUpdatedAt()).isAfter(created);
        assertThat(reloaded.getCreatedAt()).isEqualTo(created);
    }
}
