package dev.aquilacms.cms.repository;

import dev.aquilacms.cms.model.MediaAsset;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * The media library's rows. Spring Data implements this interface at startup; {@code JpaRepository} already brings
 * {@code findById}, {@code findAll}, {@code save} and {@code delete}, so nothing has to be declared here.
 */
public interface CmsMediaAssetRepository extends JpaRepository<MediaAsset, Long> {}
