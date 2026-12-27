package com.example.brokenrecords.notarecord;

import dev.aquilacms.cms.content.CmsField;
import dev.aquilacms.cms.content.CmsRecords;
import dev.aquilacms.cms.content.CmsType;
import dev.aquilacms.core.Model;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import java.util.List;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/** A site whose record class doesn't extend {@code RecordModel} (RecordStartupIT). */
@SpringBootApplication
public class NotARecordApp {

    public static class Part {
    }

    @Entity
    @CmsType(apiId = "thing")
    public static class Thing extends Model {

        @CmsField(title = true)
        private String title;

        @CmsField
        @CmsRecords
        @Column(length = 2000)
        private List<Part> parts;

        public String getTitle() { return title; }
        public void setTitle(String title) { this.title = title; }

        public List<Part> getParts() { return parts; }
        public void setParts(List<Part> parts) { this.parts = parts; }
    }
}
