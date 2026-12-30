package dev.aquilacms.cms.repository;

import dev.aquilacms.cms.model.CmsRevision;
import dev.aquilacms.cms.model.RevisionState;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Spring Data writes this interface's implementation at startup: a method named {@code findBy...And...} becomes the
 * matching query, and {@code @Query} gives the query by hand where a name can't say it.
 */
public interface CmsRevisionRepository extends JpaRepository<CmsRevision, Long> {

    /** One item's revision in the given state; empty when it has none. {@code entityType} is the type's apiId. */
    Optional<CmsRevision> findByEntityTypeAndEntityIdAndState(String entityType, long entityId, RevisionState state);

    /** The revisions in the given state of several items of one type, in one query. Items without one are left out. */
    List<CmsRevision> findByEntityTypeAndStateAndEntityIdIn(String entityType, RevisionState state,
            Collection<Long> entityIds);

    /**
     * Which of the given items have a pending revision: one query for a whole list page instead of one per row.
     * {@code @Query} holds JPQL, which names entities and their Java fields ({@code CmsRevision r}, {@code r.entityId})
     * rather than tables and columns; Hibernate translates it to the database's SQL, and {@code :ids} binds a whole
     * collection as an {@code IN} list.
     */
    @Query("select r.entityId from CmsRevision r where r.entityType = :type and r.state = :state"
            + " and r.entityId in :ids")
    List<Long> findEntityIdsWithState(@Param("type") String type, @Param("state") RevisionState state,
            @Param("ids") Collection<Long> ids);

    /** Removes every revision of one item, whatever its state. A derived delete, so the caller needs a transaction. */
    void deleteByEntityTypeAndEntityId(String entityType, long entityId);

    /** One row per entity type that has revisions: {@code [entityType, count]}. For the orphan check at startup. */
    @Query("select r.entityType, count(r) from CmsRevision r group by r.entityType")
    List<Object[]> countByEntityType();
}
