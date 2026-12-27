package com.example.testhost.content;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;

/**
 * Unmanaged and not a {@code Model}: its identifier is {@code cardKey}, and it also has an ordinary column called
 * {@code id}. It is the inverse side of {@link TestPlain#getCard()}, so deleting a plain item must not assume that
 * {@code e.id} is the identifier of every entity it looks at (DeleteIT).
 */
@Entity
@Table(name = "test_plain_card")
public class TestPlainCard {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "card_key")
    private Long cardKey;

    // Not the identifier: just a column that happens to have that name.
    @Column(name = "id")
    private String id;

    @OneToOne(mappedBy = "card")
    private TestPlain plain;

    public Long getCardKey() { return cardKey; }
    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public TestPlain getPlain() { return plain; }
    public void setPlain(TestPlain plain) { this.plain = plain; }
}
