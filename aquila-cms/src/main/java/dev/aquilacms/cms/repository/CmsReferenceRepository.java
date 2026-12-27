package dev.aquilacms.cms.repository;

import dev.aquilacms.cms.model.CmsReference;
import dev.aquilacms.cms.model.ReferenceKind;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

/** Spring Data implements this interface at startup and builds each method's query from its name. */
public interface CmsReferenceRepository extends JpaRepository<CmsReference, Long> {

    List<CmsReference> findByTargetTypeAndTargetId(String targetType, long targetId);

    // Derived deletes must run inside a transaction; callers (the services) already have one.
    void deleteBySourceTypeAndSourceIdAndKind(String sourceType, long sourceId, ReferenceKind kind);

    void deleteBySourceTypeAndSourceId(String sourceType, long sourceId);
}
