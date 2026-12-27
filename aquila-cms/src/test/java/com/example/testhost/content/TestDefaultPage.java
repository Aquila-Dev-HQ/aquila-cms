package com.example.testhost.content;

import dev.aquilacms.core.DefaultEntity;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/**
 * The module's own page, used only by a site that has none. This host has {@link TestSitePage}, so Aquila leaves this
 * class out of JPA altogether: no content type, and its table stays empty.
 */
@DefaultEntity
@Entity
@Table(name = "test_default_page")
public class TestDefaultPage extends TestPageBase {
}
