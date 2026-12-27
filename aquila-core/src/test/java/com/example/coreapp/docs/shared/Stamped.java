package com.example.coreapp.docs.shared;

import com.example.coreapp.docs.base.AbstractDoc;
import dev.aquilacms.core.Model;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MappedSuperclass;

/**
 * A mapped superclass in a package that no app's {@code @EntityScan} names, as one from a shared library would be.
 * Hibernate still finds it, by walking up from the entity below it, so its base-typed field must be retargeted too.
 */
@MappedSuperclass
public abstract class Stamped extends Model {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "stamp_doc_id")
    private AbstractDoc stamp;

    public AbstractDoc getStamp() {
        return stamp;
    }

    public void setStamp(AbstractDoc stamp) {
        this.stamp = stamp;
    }
}
