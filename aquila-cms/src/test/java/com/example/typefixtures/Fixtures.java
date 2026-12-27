package com.example.typefixtures;

import dev.aquilacms.cms.content.CmsField;
import dev.aquilacms.cms.content.CmsFieldType;
import dev.aquilacms.cms.content.CmsOptions;
import dev.aquilacms.cms.content.CmsRecord;
import dev.aquilacms.cms.content.CmsRecordBase;
import dev.aquilacms.cms.content.CmsRecords;
import dev.aquilacms.cms.content.CmsType;
import dev.aquilacms.cms.content.LinkRef;
import dev.aquilacms.cms.content.MediaRef;
import dev.aquilacms.cms.content.Publication;
import dev.aquilacms.cms.content.Publishable;
import dev.aquilacms.cms.content.RecordModel;
import dev.aquilacms.cms.content.SoftDeletable;
import dev.aquilacms.cms.content.SoftDeletion;
import dev.aquilacms.cms.model.MediaAsset;
import dev.aquilacms.core.Extends;
import dev.aquilacms.core.Model;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.Lob;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MapsId;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OneToOne;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Transient;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Plain classes (no {@code @Entity}) that the scanner unit tests describe by reflection, so no database or Spring
 * context is needed. They live outside every scanned package ({@code dev.aquilacms.cms}, the host's) on purpose. Each
 * nested class is one scenario; the getters and setters are there because the scanner requires them.
 */
public final class Fixtures {

    private Fixtures() {
    }

    public enum Color { RED, BLUE }

    /** An options provider that the scanner tests treat as a bean. */
    public static class Choices implements CmsOptions {
        @Override public Map<String, String> options() { return Map.of("a", "A"); }
    }

    /** An options provider that the scanner tests treat as not being a bean. */
    public static class UnregisteredChoices implements CmsOptions {
        @Override public Map<String, String> options() { return Map.of("a", "A"); }
    }

    /** A valid link target. */
    @CmsType(apiId = "fx-target")
    public static class Target extends Model {
        @CmsField(title = true) private String name;
        public String getName() { return name; }
        public void setName(String name) { this.name = name; }
    }

    /** Fields of many Java types, to test which field type each one is given. */
    @CmsType(apiId = "fx-all")
    public static class All extends Model {
        @CmsField(title = true) private String title;
        @CmsField private String text;
        @CmsField(type = CmsFieldType.RICH_TEXT) private String rich;
        @CmsField private Integer wholeBoxed;
        @CmsField private long wholePrimitive;
        @CmsField private BigDecimal decimal;
        @CmsField private double decimalPrimitive;
        @CmsField private Boolean flagBoxed;
        @CmsField private boolean flagPrimitive;
        @CmsField private LocalDate day;
        @CmsField private Instant moment;
        @CmsField private Color color;
        @CmsField @ElementCollection private List<String> tags;
        @CmsField @ManyToOne private MediaAsset cover;
        @CmsField @ManyToMany @OrderColumn private List<MediaAsset> gallery;
        @CmsField @ManyToOne private Target one;
        @CmsField @ManyToMany private List<Target> many;
        private String internalNote;
        public String getTitle() { return title; }
        public void setTitle(String v) { title = v; }
        public String getText() { return text; }
        public void setText(String v) { text = v; }
        public String getRich() { return rich; }
        public void setRich(String v) { rich = v; }
        public Integer getWholeBoxed() { return wholeBoxed; }
        public void setWholeBoxed(Integer v) { wholeBoxed = v; }
        public long getWholePrimitive() { return wholePrimitive; }
        public void setWholePrimitive(long v) { wholePrimitive = v; }
        public BigDecimal getDecimal() { return decimal; }
        public void setDecimal(BigDecimal v) { decimal = v; }
        public double getDecimalPrimitive() { return decimalPrimitive; }
        public void setDecimalPrimitive(double v) { decimalPrimitive = v; }
        public Boolean getFlagBoxed() { return flagBoxed; }
        public void setFlagBoxed(Boolean v) { flagBoxed = v; }
        public boolean isFlagPrimitive() { return flagPrimitive; }
        public void setFlagPrimitive(boolean v) { flagPrimitive = v; }
        public LocalDate getDay() { return day; }
        public void setDay(LocalDate v) { day = v; }
        public Instant getMoment() { return moment; }
        public void setMoment(Instant v) { moment = v; }
        public Color getColor() { return color; }
        public void setColor(Color v) { color = v; }
        public List<String> getTags() { return tags; }
        public void setTags(List<String> v) { tags = v; }
        public MediaAsset getCover() { return cover; }
        public void setCover(MediaAsset v) { cover = v; }
        public List<MediaAsset> getGallery() { return gallery; }
        public void setGallery(List<MediaAsset> v) { gallery = v; }
        public Target getOne() { return one; }
        public void setOne(Target v) { one = v; }
        public List<Target> getMany() { return many; }
        public void setMany(List<Target> v) { many = v; }
        public String getInternalNote() { return internalNote; }
        public void setInternalNote(String v) { internalNote = v; }
    }

    /** Bean Validation annotations the scanner turns into form constraints. */
    @CmsType(apiId = "fx-constraints")
    public static class Constraints extends Model {
        @CmsField(title = true) @NotBlank @Size(max = 200) private String title;
        @CmsField @NotNull private Integer notNull;
        @CmsField @NotEmpty @ElementCollection private List<String> notEmpty;
        @CmsField @Min(0) @Max(10) private Integer bounded;
        @CmsField @DecimalMin("0.5") @DecimalMax("9.5") private BigDecimal decimalBounded;
        @CmsField private Integer plain;
        public String getTitle() { return title; }
        public void setTitle(String v) { title = v; }
        public Integer getNotNull() { return notNull; }
        public void setNotNull(Integer v) { notNull = v; }
        public List<String> getNotEmpty() { return notEmpty; }
        public void setNotEmpty(List<String> v) { notEmpty = v; }
        public Integer getBounded() { return bounded; }
        public void setBounded(Integer v) { bounded = v; }
        public BigDecimal getDecimalBounded() { return decimalBounded; }
        public void setDecimalBounded(BigDecimal v) { decimalBounded = v; }
        public Integer getPlain() { return plain; }
        public void setPlain(Integer v) { plain = v; }
    }

    /** Where a string field's maximum length comes from. */
    @CmsType(apiId = "fx-lengths")
    public static class Lengths extends Model {
        @CmsField(title = true) private String plain;
        @CmsField @jakarta.persistence.Column(length = 40) private String columnSized;
        @CmsField @jakarta.persistence.Lob private String lob;
        @CmsField @Size(max = 10) @jakarta.persistence.Column(length = 40) private String sizeWins;
        @CmsField @Size(max = 3) @ElementCollection private List<String> tags;
        @CmsField @jakarta.persistence.Column(columnDefinition = "text") private String definedColumn;
        @CmsField @JdbcTypeCode(SqlTypes.LONG32VARCHAR) private String typeCoded;
        @CmsField @Size(max = 5000) @JdbcTypeCode(SqlTypes.LONG32VARCHAR) private String typeCodedSized;
        @CmsField @Size(max = 8000) @jakarta.persistence.Lob private String lobSized;
        public String getDefinedColumn() { return definedColumn; }
        public void setDefinedColumn(String v) { definedColumn = v; }
        public String getTypeCoded() { return typeCoded; }
        public void setTypeCoded(String v) { typeCoded = v; }
        public String getTypeCodedSized() { return typeCodedSized; }
        public void setTypeCodedSized(String v) { typeCodedSized = v; }
        public String getLobSized() { return lobSized; }
        public void setLobSized(String v) { lobSized = v; }
        public String getPlain() { return plain; }
        public void setPlain(String v) { plain = v; }
        public String getColumnSized() { return columnSized; }
        public void setColumnSized(String v) { columnSized = v; }
        public String getLob() { return lob; }
        public void setLob(String v) { lob = v; }
        public String getSizeWins() { return sizeWins; }
        public void setSizeWins(String v) { sizeWins = v; }
        public List<String> getTags() { return tags; }
        public void setTags(List<String> v) { tags = v; }
    }

    /** Explicit order wins over declaration order. */
    @CmsType(apiId = "fx-order")
    public static class Ordered extends Model {
        @CmsField(title = true) private String title;
        @CmsField private String second;
        @CmsField(order = 2) private String explicitTwo;
        @CmsField(order = 1) private String explicitOne;
        public String getTitle() { return title; }
        public void setTitle(String v) { title = v; }
        public String getSecond() { return second; }
        public void setSecond(String v) { second = v; }
        public String getExplicitTwo() { return explicitTwo; }
        public void setExplicitTwo(String v) { explicitTwo = v; }
        public String getExplicitOne() { return explicitOne; }
        public void setExplicitOne(String v) { explicitOne = v; }
    }

    /** What a module would ship: an annotated base (not an entity) that a site extends. */
    @CmsType(apiId = "fx-inherited", publicApi = true)
    public abstract static class Base extends Model {
        @CmsField(title = true) private String title;
        public String getTitle() { return title; }
        public void setTitle(String v) { title = v; }
    }

    public static class Sub extends Base {
        @CmsField private String extra;
        public String getExtra() { return extra; }
        public void setExtra(String v) { extra = v; }
    }

    /** An extension of {@link Target}. */
    @Extends(Target.class)
    public static class TargetExt extends Model {
        @OneToOne @MapsId private Target target;
        @CmsField private String seo;
        public Target getTarget() { return target; }
        public void setTarget(Target v) { target = v; }
        public String getSeo() { return seo; }
        public void setSeo(String v) { seo = v; }
    }

    /** Declares {@code name}, which {@link Target} already has. */
    @Extends(Target.class)
    public static class ClashingExt extends Model {
        @OneToOne @MapsId private Target target;
        @CmsField private String name;
        public Target getTarget() { return target; }
        public void setTarget(Target v) { target = v; }
        public String getName() { return name; }
        public void setName(String v) { name = v; }
    }

    /** Declares {@code seo}, which {@link TargetExt} already has. */
    @Extends(Target.class)
    public static class SecondExt extends Model {
        @OneToOne @MapsId private Target target;
        @CmsField private String seo;
        public Target getTarget() { return target; }
        public void setTarget(Target v) { target = v; }
        public String getSeo() { return seo; }
        public void setSeo(String v) { seo = v; }
    }

    @Extends(Target.class)
    @CmsType(apiId = "fx-ext-type")
    public static class TypedExt extends Model {
        @OneToOne @MapsId private Target target;
        @CmsField private String seo;
        public Target getTarget() { return target; }
        public void setTarget(Target v) { target = v; }
        public String getSeo() { return seo; }
        public void setSeo(String v) { seo = v; }
    }

    /** A valid type that failure fixtures extend, adding one bad field each; {@code @CmsType} is inherited. */
    @CmsType(apiId = "fx-bad")
    public abstract static class Titled extends Model {
        @CmsField(title = true) private String title;
        public String getTitle() { return title; }
        public void setTitle(String v) { title = v; }
    }

    @CmsType(apiId = "fx-no-title")
    public static class NoTitle extends Model {
        @CmsField private String name;
        public String getName() { return name; }
        public void setName(String v) { name = v; }
    }

    public static class TwoTitles extends Titled {
        @CmsField(title = true) private String other;
        public String getOther() { return other; }
        public void setOther(String v) { other = v; }
    }

    @CmsType(apiId = "fx-number-title")
    public static class NumberTitle extends Model {
        @CmsField(title = true) private Integer count;
        public Integer getCount() { return count; }
        public void setCount(Integer v) { count = v; }
    }

    public static class MapField extends Titled {
        @CmsField private Map<String, String> data;
        public Map<String, String> getData() { return data; }
        public void setData(Map<String, String> v) { data = v; }
    }

    public static class SearchableNumber extends Titled {
        @CmsField(searchable = true) private Integer count;
        public Integer getCount() { return count; }
        public void setCount(Integer v) { count = v; }
    }

    public static class FilterableString extends Titled {
        @CmsField(filterable = true) private String code;
        public String getCode() { return code; }
        public void setCode(String v) { code = v; }
    }

    public static class RichNumber extends Titled {
        @CmsField(type = CmsFieldType.RICH_TEXT) private Integer count;
        public Integer getCount() { return count; }
        public void setCount(Integer v) { count = v; }
    }

    /** Not a {@code @CmsType}, so a link to it is an error. */
    public static class Unmanaged extends Model {
    }

    public static class BadLink extends Titled {
        @CmsField @ManyToOne private Unmanaged other;
        public Unmanaged getOther() { return other; }
        public void setOther(Unmanaged v) { other = v; }
    }

    public static class NoSetter extends Titled {
        @CmsField private String code;
        public String getCode() { return code; }
    }

    public static class OneToOneLink extends Titled {
        @CmsField @OneToOne private Target other;
        public Target getOther() { return other; }
        public void setOther(Target v) { other = v; }
    }

    public static class OneToManyLinks extends Titled {
        @CmsField @OneToMany private List<Target> others;
        public List<Target> getOthers() { return others; }
        public void setOthers(List<Target> v) { others = v; }
    }

    public static class UnorderedGallery extends Titled {
        @CmsField @ManyToMany private List<MediaAsset> gallery;
        public List<MediaAsset> getGallery() { return gallery; }
        public void setGallery(List<MediaAsset> v) { gallery = v; }
    }

    @CmsType(apiId = "Not_Url_Safe")
    public static class BadApiId extends Model {
        @CmsField(title = true) private String title;
        public String getTitle() { return title; }
        public void setTitle(String v) { title = v; }
    }

    /** A field named like a list-query parameter ({@code status}), which could never be filtered on. */
    public static class ReservedName extends Titled {
        @CmsField private String status;
        public String getStatus() { return status; }
        public void setStatus(String v) { status = v; }
    }

    /** The same, on an extension: extension fields share the item's query parameters. */
    @Extends(Target.class)
    public static class ReservedExt extends Model {
        @OneToOne @MapsId private Target target;
        @CmsField private Integer limit;
        public Target getTarget() { return target; }
        public void setTarget(Target v) { target = v; }
        public Integer getLimit() { return limit; }
        public void setLimit(Integer v) { limit = v; }
    }

    /** Publishable, but the embedded field is not called {@code publication}. */
    public static class MisnamedPublication extends Titled implements Publishable {
        @Embedded private Publication pub = new Publication();
        @Override public Publication getPublication() { return pub; }
    }

    /** SoftDeletable, with a field of the right name that Hibernate won't map ({@code @Transient}). */
    public static class TransientSoftDeletion extends Titled implements SoftDeletable {
        @Transient private SoftDeletion softDeletion = new SoftDeletion();
        @Override public SoftDeletion getSoftDeletion() { return softDeletion; }
    }

    /** Both capabilities, named correctly, the publication inherited from a superclass. */
    public abstract static class PublishedBase extends Titled implements Publishable {
        @Embedded private Publication publication = new Publication();
        @Override public Publication getPublication() { return publication; }
    }

    public static class WellNamedCapabilities extends PublishedBase implements SoftDeletable {
        @Embedded private SoftDeletion softDeletion = new SoftDeletion();
        @Override public SoftDeletion getSoftDeletion() { return softDeletion; }
    }

    /** A default sort on a key that can't be sorted on: tags have no single value. */
    @CmsType(apiId = "fx-bad-sort", defaultSort = "-title,tags")
    public static class BadDefaultSort extends Model {
        @CmsField(title = true) private String title;
        @CmsField @ElementCollection private List<String> tags;
        public String getTitle() { return title; }
        public void setTitle(String v) { title = v; }
        public List<String> getTags() { return tags; }
        public void setTags(List<String> v) { tags = v; }
    }

    /** {@code publishedAt} is only a sort key on a Publishable type. */
    @CmsType(apiId = "fx-unpublishable-sort", defaultSort = "-publishedAt")
    public static class PublishedAtWithoutPublication extends Model {
        @CmsField(title = true) private String title;
        public String getTitle() { return title; }
        public void setTitle(String v) { title = v; }
    }

    /** Every kind of valid key: a field, a link by its target's title, and built-in columns. */
    @CmsType(apiId = "fx-good-sort", defaultSort = "-one, title,createdAt,-updatedAt")
    public static class GoodDefaultSort extends Model {
        @CmsField(title = true) private String title;
        @CmsField @ManyToOne private Target one;
        public String getTitle() { return title; }
        public void setTitle(String v) { title = v; }
        public Target getOne() { return one; }
        public void setOne(Target v) { one = v; }
    }

    /** A link target the public API serves. */
    @CmsType(apiId = "fx-public-target", publicApi = true)
    public static class PublicTarget extends Model {
        @CmsField(title = true) private String name;
        public String getName() { return name; }
        public void setName(String name) { this.name = name; }
    }

    /** A public type linking to a private type ({@link Target}) and to a public one: only the latter is public. */
    @CmsType(apiId = "fx-public-links", publicApi = true)
    public static class PublicLinks extends Model {
        @CmsField(title = true) private String title;
        @CmsField @ManyToOne private Target hidden;
        @CmsField @ManyToMany @OrderColumn private List<Target> hiddenMany;
        @CmsField @ManyToOne private PublicTarget shown;
        @CmsField @ManyToMany @OrderColumn private List<PublicTarget> shownMany;
        public String getTitle() { return title; }
        public void setTitle(String v) { title = v; }
        public Target getHidden() { return hidden; }
        public void setHidden(Target v) { hidden = v; }
        public List<Target> getHiddenMany() { return hiddenMany; }
        public void setHiddenMany(List<Target> v) { hiddenMany = v; }
        public PublicTarget getShown() { return shown; }
        public void setShown(PublicTarget v) { shown = v; }
        public List<PublicTarget> getShownMany() { return shownMany; }
        public void setShownMany(List<PublicTarget> v) { shownMany = v; }
    }

    /** A public type whose default sort starts with a link to a private type: public lists skip that key. */
    @CmsType(apiId = "fx-public-hidden-sort", publicApi = true, defaultSort = "hidden,-title")
    public static class PublicHiddenDefaultSort extends Model {
        @CmsField(title = true) private String title;
        @CmsField @ManyToOne private Target hidden;
        public String getTitle() { return title; }
        public void setTitle(String v) { title = v; }
        public Target getHidden() { return hidden; }
        public void setHidden(Target v) { hidden = v; }
    }

    /** The same default sort on a type the public API doesn't serve: no public lists, so nothing to warn about. */
    @CmsType(apiId = "fx-private-hidden-sort", defaultSort = "hidden,-title")
    public static class PrivateHiddenDefaultSort extends Model {
        @CmsField(title = true) private String title;
        @CmsField @ManyToOne private Target hidden;
        public String getTitle() { return title; }
        public void setTitle(String v) { title = v; }
        public Target getHidden() { return hidden; }
        public void setHidden(Target v) { hidden = v; }
    }

    /** Annotated, but deliberately not a Model; the test casts it to get past the compiler. */
    @CmsType(apiId = "fx-not-model")
    public static class NotAModel {
    }

    @CmsType(apiId = "fx-options-number")
    public static class OptionsOnNumber extends Model {
        @CmsField(title = true) private String name;
        @CmsField(options = Choices.class) private Integer count;
        public String getName() { return name; }
        public void setName(String v) { name = v; }
        public Integer getCount() { return count; }
        public void setCount(Integer v) { count = v; }
    }

    @CmsType(apiId = "fx-options-unregistered")
    public static class OptionsWithoutBean extends Model {
        @CmsField(title = true) private String name;
        @CmsField(options = UnregisteredChoices.class) private String choice;
        public String getName() { return name; }
        public void setName(String v) { name = v; }
        public String getChoice() { return choice; }
        public void setChoice(String v) { choice = v; }
    }

    @CmsType(apiId = "fx-options-typed")
    public static class OptionsWithExplicitType extends Model {
        @CmsField(title = true) private String name;
        @CmsField(options = Choices.class, type = CmsFieldType.RICH_TEXT) private String choice;
        public String getName() { return name; }
        public void setName(String v) { name = v; }
        public String getChoice() { return choice; }
        public void setChoice(String v) { choice = v; }
    }

    // ---- record classes (RecordScannerTest) --------------------------------------------------------------------

    /** A record base; its field is a field of every subclass. */
    @CmsRecordBase(suffix = "Section")
    public abstract static class Section extends RecordModel {
        @CmsField private String anchor;
        public String getAnchor() { return anchor; }
        public void setAnchor(String v) { anchor = v; }
    }

    public static class HeroSection extends Section {
        @CmsField private String heading;
        public String getHeading() { return heading; }
        public void setHeading(String v) { heading = v; }
    }

    public static class ImageGallerySection extends Section {
        @CmsField private List<MediaRef> images;
        public List<MediaRef> getImages() { return images; }
        public void setImages(List<MediaRef> v) { images = v; }
    }

    @CmsRecord(name = "x")
    public static class PinnedSection extends Section {
        @CmsField private String heading;
        public String getHeading() { return heading; }
        public void setHeading(String v) { heading = v; }
    }

    /** Belongs to the test host's sections but is outside its packages, like a module's record class. */
    public static class OutsideSection extends com.example.testhost.content.TestSection {
        @CmsField private String code;
        public String getCode() { return code; }
        public void setCode(String v) { code = v; }
    }

    /** One field of every kind a record may have; {@code status} is only a reserved name on an entity. */
    public static class AllKinds extends RecordModel {
        @CmsField private String text;
        @CmsField(type = CmsFieldType.LONG_TEXT) private String longText;
        @CmsField(type = CmsFieldType.RICH_TEXT) private String rich;
        @CmsField private Integer whole;
        @CmsField private long wholePrimitive;
        @CmsField private BigDecimal decimal;
        @CmsField private Double floating;
        @CmsField private boolean flag;
        @CmsField private LocalDate day;
        @CmsField private Instant moment;
        @CmsField private Color color;
        @CmsField(options = Choices.class) private String choice;
        @CmsField private List<String> tags;
        @CmsField private MediaRef cover;
        @CmsField private List<MediaRef> gallery;
        @CmsField private LinkRef<Target> one;
        @CmsField private List<LinkRef<Target>> many;
        @CmsField private List<HeroSection> plainList;
        @CmsField private List<Section> mixedList;
        @CmsField @NotBlank @Size(max = 80) private String limited;
        @CmsField private String status;
        public String getText() { return text; }
        public void setText(String v) { text = v; }
        public String getLongText() { return longText; }
        public void setLongText(String v) { longText = v; }
        public String getRich() { return rich; }
        public void setRich(String v) { rich = v; }
        public Integer getWhole() { return whole; }
        public void setWhole(Integer v) { whole = v; }
        public long getWholePrimitive() { return wholePrimitive; }
        public void setWholePrimitive(long v) { wholePrimitive = v; }
        public BigDecimal getDecimal() { return decimal; }
        public void setDecimal(BigDecimal v) { decimal = v; }
        public Double getFloating() { return floating; }
        public void setFloating(Double v) { floating = v; }
        public boolean isFlag() { return flag; }
        public void setFlag(boolean v) { flag = v; }
        public LocalDate getDay() { return day; }
        public void setDay(LocalDate v) { day = v; }
        public Instant getMoment() { return moment; }
        public void setMoment(Instant v) { moment = v; }
        public Color getColor() { return color; }
        public void setColor(Color v) { color = v; }
        public String getChoice() { return choice; }
        public void setChoice(String v) { choice = v; }
        public List<String> getTags() { return tags; }
        public void setTags(List<String> v) { tags = v; }
        public MediaRef getCover() { return cover; }
        public void setCover(MediaRef v) { cover = v; }
        public List<MediaRef> getGallery() { return gallery; }
        public void setGallery(List<MediaRef> v) { gallery = v; }
        public LinkRef<Target> getOne() { return one; }
        public void setOne(LinkRef<Target> v) { one = v; }
        public List<LinkRef<Target>> getMany() { return many; }
        public void setMany(List<LinkRef<Target>> v) { many = v; }
        public List<HeroSection> getPlainList() { return plainList; }
        public void setPlainList(List<HeroSection> v) { plainList = v; }
        public List<Section> getMixedList() { return mixedList; }
        public void setMixedList(List<Section> v) { mixedList = v; }
        public String getLimited() { return limited; }
        public void setLimited(String v) { limited = v; }
        public String getStatus() { return status; }
        public void setStatus(String v) { status = v; }
    }

    /** A record class that contains itself. */
    public static class Tree extends RecordModel {
        @CmsField private String label;
        @CmsField private List<Tree> children;
        public String getLabel() { return label; }
        public void setLabel(String v) { label = v; }
        public List<Tree> getChildren() { return children; }
        public void setChildren(List<Tree> v) { children = v; }
    }

    /** A record class in every respect but the superclass. */
    public static class NotARecord {
        @CmsField private String label;
        public String getLabel() { return label; }
        public void setLabel(String v) { label = v; }
    }

    /** Abstract, without {@code @CmsRecordBase}. */
    public abstract static class UnmarkedBase extends RecordModel {
    }

    /** The same as an interface. */
    public interface UnmarkedInterface {
    }

    @CmsRecordBase
    public abstract static class ChildlessBase extends RecordModel {
    }

    /** A base may be an interface, so the compiler doesn't make its classes extend {@code RecordModel}. */
    @CmsRecordBase
    public interface InterfaceBase {
    }

    public static class StrayMember implements InterfaceBase {
    }

    /** Would be named {@code hero}, like {@link HeroSection}. */
    public static class Hero extends RecordModel {
    }

    public static class NoDefaultConstructor extends RecordModel {
        public NoDefaultConstructor(String label) { }
    }

    public static class HiddenConstructor extends RecordModel {
        HiddenConstructor() { }
    }

    public static class RecordNoSetter extends RecordModel {
        @CmsField private String code;
        public String getCode() { return code; }
    }

    @CmsRecord(name = " ")
    public static class BlankName extends RecordModel {
    }

    @Entity
    public static class RecordEntity extends RecordModel {
    }

    public static class UnderscoreName extends RecordModel {
        @CmsField private String _code;
        public String get_code() { return _code; }
        public void set_code(String v) { _code = v; }
    }

    public static class RecordWithColumn extends RecordModel {
        @CmsField @Column(length = 40) private String code;
        public String getCode() { return code; }
        public void setCode(String v) { code = v; }
    }

    public static class RecordWithRelation extends RecordModel {
        @CmsField @ManyToOne private Target other;
        public Target getOther() { return other; }
        public void setOther(Target v) { other = v; }
    }

    public static class RecordHoldingEntity extends RecordModel {
        @CmsField private Target other;
        public Target getOther() { return other; }
        public void setOther(Target v) { other = v; }
    }

    public static class RecordHoldingEntities extends RecordModel {
        @CmsField private List<Target> others;
        public List<Target> getOthers() { return others; }
        public void setOthers(List<Target> v) { others = v; }
    }

    /** {@code @CmsRecords} is allowed inside a record, but doesn't make an entity a record. */
    public static class RecordHoldingEntitiesAsRecords extends RecordModel {
        @CmsField @CmsRecords private List<Target> others;
        public List<Target> getOthers() { return others; }
        public void setOthers(List<Target> v) { others = v; }
    }

    public static class RecordHoldingAsset extends RecordModel {
        @CmsField private MediaAsset image;
        public MediaAsset getImage() { return image; }
        public void setImage(MediaAsset v) { image = v; }
    }

    public static class RecordHoldingAssets extends RecordModel {
        @CmsField private List<MediaAsset> images;
        public List<MediaAsset> getImages() { return images; }
        public void setImages(List<MediaAsset> v) { images = v; }
    }

    public static class RecordHoldingMap extends RecordModel {
        @CmsField private Map<String, String> data;
        public Map<String, String> getData() { return data; }
        public void setData(Map<String, String> v) { data = v; }
    }

    /** {@code note} looks stored, and on an entity it would be. */
    public static class RecordWithPlainField extends RecordModel {
        @CmsField private String code;
        private String note;
        public String getCode() { return code; }
        public void setCode(String v) { code = v; }
        public String getNote() { return note; }
        public void setNote(String v) { note = v; }
    }

    @CmsRecordBase
    public abstract static class BaseWithPlainField extends RecordModel {
        private String note;
        public String getNote() { return note; }
        public void setNote(String v) { note = v; }
    }

    public static class InheritsPlainField extends BaseWithPlainField {
        @CmsField private String code;
        public String getCode() { return code; }
        public void setCode(String v) { code = v; }
    }

    /** Fields that are plainly not meant to be stored. */
    public static class RecordWithUnstoredFields extends RecordModel {
        private static final String PREFIX = "no. ";
        private static int made;
        @CmsField private String code;
        private transient String shown;
        public RecordWithUnstoredFields() { made++; }
        public String getCode() { return code; }
        public void setCode(String v) { code = v; }
        public String getShown() { return shown == null ? PREFIX + code + " of " + made : shown; }
        public void setShown(String v) { shown = v; }
    }

    public static class RecordHoldingUnmarkedBase extends RecordModel {
        @CmsField private List<UnmarkedBase> items;
        public List<UnmarkedBase> getItems() { return items; }
        public void setItems(List<UnmarkedBase> v) { items = v; }
    }

    public static class BadLinkRef extends RecordModel {
        @CmsField private LinkRef<Unmanaged> other;
        public LinkRef<Unmanaged> getOther() { return other; }
        public void setOther(LinkRef<Unmanaged> v) { other = v; }
    }

    public static class RawLinkRef extends RecordModel {
        @CmsField @SuppressWarnings("rawtypes") private LinkRef other;
        public LinkRef getOther() { return other; }
        public void setOther(LinkRef v) { other = v; }
    }

    public static class RawLinkRefs extends RecordModel {
        @CmsField @SuppressWarnings("rawtypes") private List<LinkRef> others;
        public List<LinkRef> getOthers() { return others; }
        public void setOthers(List<LinkRef> v) { others = v; }
    }

    public static class RecordTitle extends RecordModel {
        @CmsField(title = true) private String code;
        public String getCode() { return code; }
        public void setCode(String v) { code = v; }
    }

    public static class RecordListed extends RecordModel {
        @CmsField(listed = true) private String code;
        public String getCode() { return code; }
        public void setCode(String v) { code = v; }
    }

    public static class RecordSearchable extends RecordModel {
        @CmsField(searchable = true) private String code;
        public String getCode() { return code; }
        public void setCode(String v) { code = v; }
    }

    public static class RecordFilterable extends RecordModel {
        @CmsField(filterable = true) private String code;
        public String getCode() { return code; }
        public void setCode(String v) { code = v; }
    }

    // ---- entities with lists of records (CmsTypeScannerTest) -----------------------------------------------------

    public static class WithRecords extends Titled {
        @CmsField @CmsRecords @Column(length = 5000) private List<HeroSection> heroes;
        @CmsField @NotEmpty @Size(max = 3) @CmsRecords @Column(length = 5000) private List<Section> sections;
        public List<HeroSection> getHeroes() { return heroes; }
        public void setHeroes(List<HeroSection> v) { heroes = v; }
        public List<Section> getSections() { return sections; }
        public void setSections(List<Section> v) { sections = v; }
    }

    public static class ForgotRecords extends Titled {
        @CmsField private List<HeroSection> items;
        public List<HeroSection> getItems() { return items; }
        public void setItems(List<HeroSection> v) { items = v; }
    }

    public static class ForgotRecordsAndModel extends Titled {
        @CmsField private List<NotARecord> items;
        public List<NotARecord> getItems() { return items; }
        public void setItems(List<NotARecord> v) { items = v; }
    }

    // Lists that say how they are stored, wrongly, but not as records.
    public static class ElementCollectionOfObjects extends Titled {
        @CmsField @ElementCollection private List<NotARecord> items;
        public List<NotARecord> getItems() { return items; }
        public void setItems(List<NotARecord> v) { items = v; }
    }

    public static class OneToManyOfObjects extends Titled {
        @CmsField @OneToMany private List<NotARecord> items;
        public List<NotARecord> getItems() { return items; }
        public void setItems(List<NotARecord> v) { items = v; }
    }

    public static class ManyToManyOfObjects extends Titled {
        @CmsField @ManyToMany private List<NotARecord> items;
        public List<NotARecord> getItems() { return items; }
        public void setItems(List<NotARecord> v) { items = v; }
    }

    public static class RecordsInASet extends Titled {
        @CmsField @CmsRecords @Column(length = 5000) private Set<HeroSection> items;
        public Set<HeroSection> getItems() { return items; }
        public void setItems(Set<HeroSection> v) { items = v; }
    }

    public static class RecordsOfAWildcard extends Titled {
        @CmsField @CmsRecords @Column(length = 5000) private List<? extends Section> items;
        public List<? extends Section> getItems() { return items; }
        public void setItems(List<? extends Section> v) { items = v; }
    }

    public static class RecordsWithoutColumn extends Titled {
        @CmsField @CmsRecords private List<HeroSection> items;
        public List<HeroSection> getItems() { return items; }
        public void setItems(List<HeroSection> v) { items = v; }
    }

    public static class RecordsInALob extends Titled {
        @CmsField @CmsRecords @Column @Lob private List<HeroSection> items;
        public List<HeroSection> getItems() { return items; }
        public void setItems(List<HeroSection> v) { items = v; }
    }

    public static class RecordsInADefinedColumn extends Titled {
        @CmsField @CmsRecords @Column(columnDefinition = "text") private List<HeroSection> items;
        public List<HeroSection> getItems() { return items; }
        public void setItems(List<HeroSection> v) { items = v; }
    }

    public static class TitleRecords extends Titled {
        @CmsField(title = true) @CmsRecords @Column(length = 5000) private List<HeroSection> items;
        public List<HeroSection> getItems() { return items; }
        public void setItems(List<HeroSection> v) { items = v; }
    }

    public static class ListedRecords extends Titled {
        @CmsField(listed = true) @CmsRecords @Column(length = 5000) private List<HeroSection> items;
        public List<HeroSection> getItems() { return items; }
        public void setItems(List<HeroSection> v) { items = v; }
    }

    public static class SearchableRecords extends Titled {
        @CmsField(searchable = true) @CmsRecords @Column(length = 5000) private List<HeroSection> items;
        public List<HeroSection> getItems() { return items; }
        public void setItems(List<HeroSection> v) { items = v; }
    }

    public static class FilterableRecords extends Titled {
        @CmsField(filterable = true) @CmsRecords @Column(length = 5000) private List<HeroSection> items;
        public List<HeroSection> getItems() { return items; }
        public void setItems(List<HeroSection> v) { items = v; }
    }
}
