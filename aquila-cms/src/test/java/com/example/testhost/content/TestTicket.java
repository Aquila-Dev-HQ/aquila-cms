package com.example.testhost.content;

import dev.aquilacms.cms.content.CmsField;
import dev.aquilacms.cms.content.CmsType;
import dev.aquilacms.cms.content.Publication;
import dev.aquilacms.cms.content.Publishable;
import dev.aquilacms.core.Model;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.validation.constraints.NotBlank;

/** A String field whose options come from a bean (CmsOptionsIT). Its table comes from V9__test_options.sql. */
@Entity
@Table(name = "test_ticket")
@CmsType(apiId = "test-ticket")
public class TestTicket extends Model implements Publishable {

    @CmsField(title = true, listed = true, searchable = true)
    @NotBlank
    private String title;

    @CmsField(options = TestPriorities.class, filterable = true, listed = true)
    @Column(length = 50)
    private String priority;

    @Embedded
    private Publication publication = new Publication();

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }

    public String getPriority() { return priority; }
    public void setPriority(String priority) { this.priority = priority; }

    @Override
    public Publication getPublication() { return publication; }
}
