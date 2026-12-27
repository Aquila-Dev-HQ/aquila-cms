package com.example.testhost.content;

import dev.aquilacms.core.Model;
import jakarta.persistence.Entity;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;

/**
 * Unmanaged; the inverse side of {@link TestPlain#getBadge()}. {@code mappedBy} says "the key is on the other side"
 * (in the plain item's own row), so a badge holds no reference to its plain item and must never block deleting one.
 */
@Entity
@Table(name = "test_plain_badge")
public class TestPlainBadge extends Model {

    @OneToOne(mappedBy = "badge")
    private TestPlain plain;

    public TestPlain getPlain() { return plain; }
    public void setPlain(TestPlain plain) { this.plain = plain; }
}
