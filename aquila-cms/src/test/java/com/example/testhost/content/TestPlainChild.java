package com.example.testhost.content;

import dev.aquilacms.core.Model;
import jakarta.persistence.Entity;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** Removed with its TestPlain by {@code cascade = REMOVE} on the inverse side. */
@Entity
@Table(name = "test_plain_child")
public class TestPlainChild extends Model {

    @ManyToOne
    private TestPlain plain;

    public TestPlain getPlain() { return plain; }
    public void setPlain(TestPlain plain) { this.plain = plain; }
}
