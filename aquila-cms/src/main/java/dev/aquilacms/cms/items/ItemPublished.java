package dev.aquilacms.cms.items;

import dev.aquilacms.cms.types.CmsTypeDescriptor;
import dev.aquilacms.core.Model;

/**
 * A Spring application event: an item's live row has just been changed by publishing it (a draft went live, or a
 * pending edit was applied). A module or the site reacts with an {@code @EventListener} method taking this type: Spring
 * calls every such method of every bean when the CMS publishes the event.
 *
 * <p>A plain {@code @EventListener} is called synchronously on the publisher's thread, inside the publishing
 * transaction: what it writes commits with the publish, and if it throws, the publish is rolled back. {@code entity} is
 * the managed entity, so changes to it are saved too.
 *
 * <p>Changes a listener makes to this or any other managed entity skip the CMS's own checks (a select's options, for
 * example), but Hibernate still runs Bean Validation on them at commit, and a violation there rolls the publish back.
 * So change other rows with a bulk update (JPQL's {@code update ...}) when their validity is not yours to guarantee:
 * that loads and validates nothing.
 */
public record ItemPublished(CmsTypeDescriptor type, Model entity) {}
