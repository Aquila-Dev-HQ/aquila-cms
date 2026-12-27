package dev.aquilacms.example.blog;

import dev.aquilacms.cms.content.CmsField;
import dev.aquilacms.cms.content.RecordModel;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Example code only. Delete when a real blog module exists.
 *
 * <p>One entry of {@link Author}'s list of links: a <em>record</em>, a plain class without a table or an id column. The
 * whole list is stored as JSON in one column of the author's row.
 */
public class AuthorLink extends RecordModel {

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
