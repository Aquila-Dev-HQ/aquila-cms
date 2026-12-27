package com.example.testhost.content;

import dev.aquilacms.cms.content.CmsField;
import dev.aquilacms.cms.content.CmsType;
import dev.aquilacms.core.Model;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import java.util.ArrayList;
import java.util.List;

/** The simplest managed type: no capabilities, not public. */
@Entity
@Table(name = "test_plain")
@CmsType(apiId = "test-plain")
public class TestPlain extends Model {

    @CmsField(title = true, listed = true)
    private String label;

    // The site's own cascades: deleting the item deletes these rows, so they never block the delete.
    @OneToMany(mappedBy = "plain", cascade = CascadeType.REMOVE)
    private List<TestPlainChild> children = new ArrayList<>();

    @OneToMany(mappedBy = "plain", orphanRemoval = true)
    private List<TestPlainSheet> sheets = new ArrayList<>();

    // The owning side of a one-to-one (badge_id is in test_plain); no @CmsField, so the CMS never shows it. LAZY: the
    // badge is not loaded with the item.
    @OneToOne(fetch = FetchType.LAZY)
    private TestPlainBadge badge;

    // The same, mapped EAGER (JPA's default for @OneToOne): the stamp is loaded with the item, and its inverse side
    // points back at it. Deleting the item must still work (DeleteIT). Column from V6__test_eager_inverse_one_to_one.sql.
    @OneToOne
    private TestPlainStamp stamp;

    // An inverse side whose entity uses another identifier and has a plain "id" column. LAZY, the way a site would
    // map it: the delete must still work (DeleteIT). Columns of this and the next one from V7__test_review_fixtures.sql.
    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "card_key")
    private TestPlainCard card;

    // EAGER, with the inverse side declared on a @MappedSuperclass (TestPlainMarkBase).
    @OneToOne
    private TestPlainMark mark;

    public String getLabel() { return label; }
    public void setLabel(String label) { this.label = label; }

    public TestPlainBadge getBadge() { return badge; }
    public void setBadge(TestPlainBadge badge) { this.badge = badge; }

    public TestPlainStamp getStamp() { return stamp; }
    public void setStamp(TestPlainStamp stamp) { this.stamp = stamp; }

    public TestPlainCard getCard() { return card; }
    public void setCard(TestPlainCard card) { this.card = card; }

    public TestPlainMark getMark() { return mark; }
    public void setMark(TestPlainMark mark) { this.mark = mark; }
}
