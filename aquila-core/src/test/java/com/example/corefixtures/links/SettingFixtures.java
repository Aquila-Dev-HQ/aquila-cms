package com.example.corefixtures.links;

import com.example.corefixtures.AbstractThing;
import dev.aquilacms.core.Model;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OneToOne;
import java.util.List;

/**
 * Plain fixtures for the orm.xml generator's unit test: every setting of every association annotation, once
 * left at its default and once changed. No JPA runs, so they would not all boot in Hibernate.
 */
@SuppressWarnings("unused")
public final class SettingFixtures {

    private SettingFixtures() {
    }

    @Entity
    public static class Defaults extends Model {
        @ManyToOne AbstractThing manyToOne;
        @OneToOne AbstractThing oneToOne;
        @OneToMany List<AbstractThing> oneToMany;
        @ManyToMany List<AbstractThing> manyToMany;
    }

    @Entity
    public static class Changed extends Model {
        // Cascades are listed out of order on purpose: the XML schema wants them in a fixed one.
        @ManyToOne(fetch = FetchType.LAZY, optional = false,
                cascade = {CascadeType.DETACH, CascadeType.REFRESH, CascadeType.REMOVE})
        AbstractThing manyToOne;

        @OneToOne(fetch = FetchType.LAZY, optional = false, orphanRemoval = true, cascade = CascadeType.REMOVE)
        AbstractThing oneToOne;

        @OneToOne(mappedBy = "owner")
        AbstractThing inverseOneToOne;

        @OneToMany(fetch = FetchType.EAGER, mappedBy = "owner", orphanRemoval = true, cascade = CascadeType.ALL)
        List<AbstractThing> oneToMany;

        @OneToMany(cascade = {CascadeType.PERSIST, CascadeType.MERGE})
        List<AbstractThing> persisted;

        @ManyToMany(fetch = FetchType.EAGER, mappedBy = "owners", cascade = CascadeType.MERGE)
        List<AbstractThing> manyToMany;
    }

    @MappedSuperclass
    public abstract static class Shared extends Model {
        @ManyToOne AbstractThing shared;
    }
}
