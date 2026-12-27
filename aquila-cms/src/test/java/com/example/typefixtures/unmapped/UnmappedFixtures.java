package com.example.typefixtures.unmapped;

import dev.aquilacms.cms.content.CmsType;
import dev.aquilacms.core.DefaultEntity;
import dev.aquilacms.core.Model;
import jakarta.persistence.Entity;
import jakarta.persistence.MappedSuperclass;

/**
 * Plain classes for UnmappedCmsTypesTest, which scans this package by itself. Nothing here is ever given to
 * Hibernate: the package is outside every scanned package, so even the {@code @Entity} classes stay unmapped, which
 * is exactly the situation the check has to judge.
 */
public final class UnmappedFixtures {

    private UnmappedFixtures() {}

    /** Forgot {@code @Entity}: warned about. */
    @CmsType(apiId = "fx-forgot")
    public static class Forgot extends Model {}

    /** Forgot {@code @Entity} and {@code extends Model}: warned about, with both fixes. */
    @CmsType(apiId = "fx-forgot-model")
    public static class ForgotModel {}

    /** A legitimate abstract base: not warned about. */
    @CmsType(apiId = "fx-abstract-base")
    public abstract static class AbstractBase extends Model {}

    /** Inherits {@code @CmsType} from the abstract base and forgot {@code @Entity}: warned about. */
    public static class InheritsCmsType extends AbstractBase {}

    /** A concrete mapped superclass: a base, never a table, so not warned about. */
    @MappedSuperclass
    @CmsType(apiId = "fx-mapped-base")
    public static class ConcreteMappedBase extends Model {}

    /** The base of a replaceable default. */
    @MappedSuperclass
    public abstract static class GadgetBase extends Model {}

    /**
     * A {@code @DefaultEntity} as a site that replaced it leaves it: still {@code @Entity}, but kept away from
     * Hibernate by {@code DefaultEntityFilter}. Not warned about.
     */
    @Entity
    @DefaultEntity
    @CmsType(apiId = "fx-gadget")
    public static class ReplacedDefault extends GadgetBase {}

    /** No {@code @CmsType} at all: not a candidate. */
    public static class NotAType extends Model {}
}
