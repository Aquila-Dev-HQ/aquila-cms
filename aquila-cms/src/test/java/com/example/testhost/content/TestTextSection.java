package com.example.testhost.content;

import dev.aquilacms.cms.content.CmsField;
import dev.aquilacms.cms.content.CmsFieldType;
import dev.aquilacms.cms.content.CmsRecord;

/** A section with words: a plain text, a rich text and a select. Stored as {@code text}. */
@CmsRecord(name = "text")
public class TestTextSection extends TestSection {

    @CmsField
    private String heading;

    @CmsField(type = CmsFieldType.RICH_TEXT)
    private String body;

    @CmsField
    private TestTone tone;

    public String getHeading() { return heading; }
    public void setHeading(String heading) { this.heading = heading; }

    public String getBody() { return body; }
    public void setBody(String body) { this.body = body; }

    public TestTone getTone() { return tone; }
    public void setTone(TestTone tone) { this.tone = tone; }
}
