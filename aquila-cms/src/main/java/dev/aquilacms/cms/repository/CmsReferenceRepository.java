package dev.aquilacms.cms.repository;

import dev.aquilacms.cms.model.CmsReference;
import dev.aquilacms.cms.model.ReferenceKind;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

/** Spring Data implements this interface at startup and builds each method's query from its name. */
public interface CmsReferenceRepository extends JpaRepository<CmsReference, Long> {

    /** Every reference that points at one row: the "what still uses this?" lookup before a delete. */
    List<CmsReference> findByTargetTypeAndTargetId(String targetType, long targetId);

    /** Removes one item's references of one kind, so that they can be written afresh after a save. */
    // Derived deletes must run inside a transaction; callers (the services) already have one.
    void deleteBySourceTypeAndSourceIdAndKind(String sourceType, long sourceId, ReferenceKind kind);

    /** Removes every reference one item holds, for when the item is deleted for good. */
    void deleteBySourceTypeAndSourceId(String sourceType, long sourceId);
}
