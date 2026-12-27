package com.example.corefixtures.choice;

import dev.aquilacms.core.DefaultEntity;
import dev.aquilacms.core.Model;
import jakarta.persistence.Entity;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MappedSuperclass;

/** Two replacements of one default, in a package of their own so a test can entity-scan them. No JPA runs. */
public final class ChoiceFixtures {

    private ChoiceFixtures() {
    }

    @MappedSuperclass
    public abstract static class AbstractNote extends Model {
    }

    @Entity
    @DefaultEntity
    public static class DefaultNote extends AbstractNote {
    }

    @Entity
    public static class FirstNote extends AbstractNote {
    }

    @Entity
    public static class SecondNote extends AbstractNote {
    }

    @Entity
    public static class NoteHolder extends Model {
        @ManyToOne AbstractNote note;
    }
}
