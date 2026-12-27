package com.example.testhost.content;

import dev.aquilacms.cms.content.CmsField;
import dev.aquilacms.cms.content.RecordModel;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * A record class as a site author writes one: one link in {@link TestAuthor}'s list. It is not an entity and has no
 * table; its values live in the author's own row.
 */
public class TestAuthorLink extends RecordModel {

    @CmsField
    @NotBlank
    @Size(max = 80)
    private String label;

    @CmsField
    @NotBlank
    @Size(max = 500)
    private String url;

    public String getLabel() { return label; }
    public void setLabel(String label) { this.label = label; }

    public String getUrl() { return url; }
    public void setUrl(String url) { this.url = url; }
}
