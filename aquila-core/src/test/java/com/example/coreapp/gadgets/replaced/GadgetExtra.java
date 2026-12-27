package com.example.coreapp.gadgets.replaced;

import com.example.coreapp.gadgets.base.AbstractGadget;
import dev.aquilacms.core.Extends;
import dev.aquilacms.core.Model;
import jakarta.persistence.Entity;
import jakarta.persistence.MapsId;
import jakarta.persistence.OneToOne;

/**
 * Extends the abstract base, so it follows whichever class is active. Here that is {@link SiteGadget};
 * the association is typed with it because Hibernate cannot point at an abstract mapped superclass.
 */
@Entity
@Extends(AbstractGadget.class)
public class GadgetExtra extends Model {

    @OneToOne
    @MapsId
    private SiteGadget target;

    private String note;
}
