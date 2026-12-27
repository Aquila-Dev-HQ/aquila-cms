package com.example.testhost;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * A host entity deliberately named like the CMS's own {@code Entry}: a host site may well have a blog "Entry" of its
 * own, and the module must not collide with it (JPA entity name, Spring Data repository bean name).
 */
@Entity
@Table(name = "host_entry")
public class Entry {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String title;

    public Long getId() { return id; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
}
