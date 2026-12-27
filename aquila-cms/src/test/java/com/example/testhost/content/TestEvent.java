package com.example.testhost.content;

import dev.aquilacms.cms.content.CmsField;
import dev.aquilacms.cms.content.CmsRecords;
import dev.aquilacms.cms.content.CmsType;
import dev.aquilacms.cms.content.Publishable;
import dev.aquilacms.cms.content.Publication;
import dev.aquilacms.core.Model;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import jakarta.validation.constraints.Size;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * An entity with three habits a site may have: it gives out and takes in copies of one list of records, it refills the
 * other list instead of replacing it, and it has a rule about two fields together, on the class. Its table is in
 * V10__test_repeater.sql.
 */
@Entity
@Table(name = "test_event")
@CmsType(apiId = "test-event")
@TestEvent.EndsAfterItStarts
public class TestEvent extends Model implements Publishable {

    @CmsField(title = true)
    private String title;

    @CmsField
    private LocalDate startsOn;

    @CmsField
    private LocalDate endsOn;

    @CmsField
    @CmsRecords
    @Column(length = 20000)
    private List<TestSection> sections = new ArrayList<>();

    @CmsField
    @CmsRecords
    @Size(max = 2)
    @Column(length = 20000)
    private List<TestAuthorLink> links = new ArrayList<>();

    @Embedded
    private Publication publication = new Publication();

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }

    public LocalDate getStartsOn() { return startsOn; }
    public void setStartsOn(LocalDate startsOn) { this.startsOn = startsOn; }

    public LocalDate getEndsOn() { return endsOn; }
    public void setEndsOn(LocalDate endsOn) { this.endsOn = endsOn; }

    public List<TestSection> getSections() { return List.copyOf(sections); }
    public void setSections(List<TestSection> sections) { this.sections = new ArrayList<>(sections); }

    public List<TestAuthorLink> getLinks() { return links; }
    public void setLinks(List<TestAuthorLink> links) {
        this.links.clear();
        this.links.addAll(links);
    }

    @Override
    public Publication getPublication() { return publication; }

    /** A Bean Validation rule of one's own: the annotation, and the class that checks it. */
    @Target(ElementType.TYPE)
    @Retention(RetentionPolicy.RUNTIME)
    @Constraint(validatedBy = EndsAfterItStarts.Check.class)
    public @interface EndsAfterItStarts {
        String message() default "must end after it starts";
        Class<?>[] groups() default {};
        Class<? extends Payload>[] payload() default {};

        class Check implements ConstraintValidator<EndsAfterItStarts, TestEvent> {
            @Override
            public boolean isValid(TestEvent e, ConstraintValidatorContext context) {
                return e.startsOn == null || e.endsOn == null || !e.endsOn.isBefore(e.startsOn);
            }
        }
    }
}
