package dev.aquilacms.cms.repository;

import dev.aquilacms.cms.model.MediaAsset;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CmsMediaAssetRepository extends JpaRepository<MediaAsset, Long> {}
