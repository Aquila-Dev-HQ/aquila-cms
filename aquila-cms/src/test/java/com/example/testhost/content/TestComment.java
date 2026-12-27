package com.example.testhost.content;

import dev.aquilacms.core.Model;
import jakarta.persistence.Entity;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** Extends {@code Model} but has no {@code @CmsType}: an ordinary site entity the CMS must ignore. */
@Entity
@Table(name = "test_comment")
public class TestComment extends Model {

    @ManyToOne
    private TestPost post;

    private String text;

    public TestPost getPost() { return post; }
    public void setPost(TestPost post) { this.post = post; }

    public String getText() { return text; }
    public void setText(String text) { this.text = text; }
}
