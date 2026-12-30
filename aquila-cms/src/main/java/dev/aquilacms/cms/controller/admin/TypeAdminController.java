package dev.aquilacms.cms.controller.admin;

import dev.aquilacms.cms.controller.dto.AdminTypeView;
import dev.aquilacms.cms.controller.dto.AdminTypeView.FieldView;
import dev.aquilacms.cms.controller.dto.AdminTypeView.RecordView;
import dev.aquilacms.cms.controller.dto.AdminTypeView.SectionView;
import dev.aquilacms.cms.records.CmsRecordRegistry;
import dev.aquilacms.cms.records.RecordDescriptor;
import dev.aquilacms.cms.types.CmsFieldDescriptor;
import dev.aquilacms.cms.types.CmsLabels;
import dev.aquilacms.cms.types.CmsOptionSources;
import dev.aquilacms.cms.types.FieldOptions;
import dev.aquilacms.cms.types.CmsTypeDescriptor;
import dev.aquilacms.cms.types.CmsTypeRegistry;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Describes the content types to the admin app, which draws its lists and forms from this. The descriptors
 * are built once at startup and the labels come from the site's messages file; only an options provider bean, asked on
 * each request, may look further (such as in the database).
 */
@RestController
@RequestMapping("/cms/api/admin/types")
public class TypeAdminController {

    private final CmsTypeRegistry types;
    private final CmsLabels labels;

    private final CmsOptionSources optionSources;

    private final CmsRecordRegistry records;

    public TypeAdminController(CmsTypeRegistry types, CmsLabels labels, CmsOptionSources optionSources,
            CmsRecordRegistry records) {
        this.records = records;
        this.types = types;
        this.labels = labels;
        this.optionSources = optionSources;
    }

    /** GET: every content type, sorted by its plural label. */
    @GetMapping
    public List<AdminTypeView> list() {
        return types.all().stream().map(this::view).sorted(Comparator.comparing(AdminTypeView::plural)).toList();
    }

    /** GET /{apiId}: one content type; 404 for an unknown one. */
    @GetMapping("/{apiId}")
    public AdminTypeView get(@PathVariable String apiId) {
        return view(types.get(apiId));
    }

    /**
     * Describes one type: its labels, its fields, the sections of its form and the record classes its items can hold.
     */
    private AdminTypeView view(CmsTypeDescriptor t) {
        List<FieldView> fields = t.fields().stream().map(this::field).toList();
        List<SectionView> sections = t.sections().stream()
                .map(s -> new SectionView(s.extensionClass() == null ? null : labels.sectionLabel(s.extensionClass()),
                        s.fieldNames()))
                .toList();
        return new AdminTypeView(t.apiId(), labels.typeName(t), labels.typePlural(t), labels.typeDescription(t),
                t.titleField(), t.publishable(), t.softDeletable(), t.isPublic(), t.defaultSort(), fields, sections,
                recordViews(t));
    }

    /** Every record class that can occur in an item of the type, by record type name. */
    private Map<String, RecordView> recordViews(CmsTypeDescriptor t) {
        Map<String, RecordView> out = new LinkedHashMap<>();
        for (RecordDescriptor r : records.reachableFrom(t)) {
            List<FieldView> fields = r.fields().stream().map(this::field).toList();
            out.put(r.name(), new RecordView(r.name(), labels.recordLabel(r), fields));
        }
        return out;
    }

    /**
     * One field with its labels and options. The {@code true} keeps the text length limit, which the public schema
     * omits.
     */
    private FieldView field(CmsFieldDescriptor f) {
        return new FieldView(f.name(), labels.fieldLabel(f), labels.fieldHelp(f), f.type().jsonName(), f.required(),
                f.listed(), f.searchable(), f.filterable(), FieldOptions.of(f, types, labels, optionSources, true));
    }
}
