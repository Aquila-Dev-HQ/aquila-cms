package com.example.testhost.content;

import dev.aquilacms.cms.content.CmsField;
import dev.aquilacms.cms.content.CmsRecord;
import dev.aquilacms.cms.content.LinkRef;
import dev.aquilacms.cms.content.MediaRef;
import java.util.ArrayList;
import java.util.List;

/** A section that refers to images and an author, and has two lists of records inside. Stored as {@code gallery}. */
@CmsRecord(name = "gallery")
public class TestGallerySection extends TestSection {

    @CmsField
    private List<MediaRef> images = new ArrayList<>();

    @CmsField
    private LinkRef<TestAuthor> photographer;

    @CmsField
    private List<TestAuthorLink> links = new ArrayList<>();

    // Rich text two levels deep, which has to be cleaned as well.
    @CmsField
    private List<TestTextSection> captions = new ArrayList<>();

    public List<MediaRef> getImages() { return images; }
    public void setImages(List<MediaRef> images) { this.images = images; }

    public LinkRef<TestAuthor> getPhotographer() { return photographer; }
    public void setPhotographer(LinkRef<TestAuthor> photographer) { this.photographer = photographer; }

    public List<TestAuthorLink> getLinks() { return links; }
    public void setLinks(List<TestAuthorLink> links) { this.links = links; }

    public List<TestTextSection> getCaptions() { return captions; }
    public void setCaptions(List<TestTextSection> captions) { this.captions = captions; }
}
