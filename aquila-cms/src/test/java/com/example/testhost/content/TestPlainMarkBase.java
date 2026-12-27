package com.example.testhost.content;

import dev.aquilacms.core.Model;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.OneToOne;

/**
 * Declares the inverse side of {@link TestPlain#getMark()} for its entity subclass {@link TestPlainMark}. A
 * {@code @MappedSuperclass} has no table of its own: its fields are mapped as the subclass's,
 * so the delete path must find an inverse attribute declared up here.
 */
@MappedSuperclass
public abstract class TestPlainMarkBase extends Model {

    @OneToOne(mappedBy = "mark")
    private TestPlain plain;

    public TestPlain getPlain() { return plain; }
    public void setPlain(TestPlain plain) { this.plain = plain; }
}
