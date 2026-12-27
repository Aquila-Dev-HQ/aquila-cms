package com.example.testhost.content;

import dev.aquilacms.core.Model;
import jakarta.persistence.Entity;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;

/**
 * Unmanaged; the inverse side of {@link TestPlain#getStamp()}, like {@link TestPlainBadge} but EAGER on both sides
 * (JPA's default for {@code @OneToOne}). Loading either end loads the other, so when a plain item is deleted its
 * stamp is in memory and still points at it: the CMS must clear that pointer before Hibernate flushes.
 */
@Entity
@Table(name = "test_plain_stamp")
public class TestPlainStamp extends Model {

    @OneToOne(mappedBy = "stamp")
    private TestPlain plain;

    public TestPlain getPlain() { return plain; }
    public void setPlain(TestPlain plain) { this.plain = plain; }
}
