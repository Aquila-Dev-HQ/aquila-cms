package com.example.testhost.content;

import dev.aquilacms.core.Model;
import jakarta.persistence.Entity;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

/** Unmanaged; its foreign key to the post is {@code on delete cascade} in the database, declared here too. */
@Entity
@Table(name = "test_note")
public class TestNote extends Model {

    @ManyToOne
    @OnDelete(action = OnDeleteAction.CASCADE)
    private TestPost post;

    public TestPost getPost() { return post; }
    public void setPost(TestPost post) { this.post = post; }
}
