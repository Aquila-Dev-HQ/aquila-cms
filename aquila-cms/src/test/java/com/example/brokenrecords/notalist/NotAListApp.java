package com.example.brokenrecords.notalist;

import dev.aquilacms.cms.content.CmsField;
import dev.aquilacms.cms.content.CmsRecords;
import dev.aquilacms.cms.content.CmsType;
import dev.aquilacms.cms.content.RecordModel;
import dev.aquilacms.core.Model;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import java.util.Set;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/** A site with {@code @CmsRecords} on something other than a list (RecordStartupIT). */
@SpringBootApplication
public class NotAListApp {

    public static class Part extends RecordModel {
    }

    @Entity
    @CmsType(apiId = "thing")
    public static class Thing extends Model {

        @CmsField(title = true)
        private String title;

        @CmsField
        @CmsRecords
        @Column(length = 2000)
        private Set<Part> parts;

        public String getTitle() { return title; }
        public void setTitle(String title) { this.title = title; }

        public Set<Part> getParts() { return parts; }
        public void setParts(Set<Part> parts) { this.parts = parts; }
    }
}
