package com.example.testhost.content;

import dev.aquilacms.cms.content.CmsField;
import dev.aquilacms.cms.content.CmsRecord;
import dev.aquilacms.cms.content.LinkRef;
import jakarta.validation.constraints.NotBlank;
import java.util.ArrayList;
import java.util.List;

/**
 * A section with the two kinds of rule that can start to refuse a value already stored: a constraint, which the class
 * may gain later, and options from a bean, which may change. It also has a link to a post, which can be the very post
 * that holds the section, and images one level deeper than a gallery's. Stored as {@code notice}.
 */
@CmsRecord(name = "notice")
public class TestNoticeSection extends TestSection {

    @CmsField
    @NotBlank
    private String text;

    @CmsField(options = TestPriorities.class)
    private String priority;

    @CmsField
    private LinkRef<TestPost> about;

    @CmsField
    private List<TestGallerySection> galleries = new ArrayList<>();

    // A name of two words, which a host's snake_case Jackson setting must not turn into link_text.
    @CmsField
    private String linkText;

    // A link to a type the public API doesn't serve, so it is left out there.
    @CmsField
    private LinkRef<TestPlain> desk;

    public String getText() { return text; }
    public void setText(String text) { this.text = text; }

    public String getPriority() { return priority; }
    public void setPriority(String priority) { this.priority = priority; }

    public LinkRef<TestPost> getAbout() { return about; }
    public void setAbout(LinkRef<TestPost> about) { this.about = about; }

    public List<TestGallerySection> getGalleries() { return galleries; }
    public void setGalleries(List<TestGallerySection> galleries) { this.galleries = galleries; }

    public String getLinkText() { return linkText; }
    public void setLinkText(String linkText) { this.linkText = linkText; }

    public LinkRef<TestPlain> getDesk() { return desk; }
    public void setDesk(LinkRef<TestPlain> desk) { this.desk = desk; }
}
