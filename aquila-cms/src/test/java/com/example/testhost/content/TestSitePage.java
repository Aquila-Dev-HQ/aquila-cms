package com.example.testhost.content;

import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/**
 * The site's own page. Extending the base is all it takes to replace {@link TestDefaultPage}: Aquila finds this class
 * in the entity scan and leaves the default out. Every link typed {@link TestPageBase} then points at this class's
 * table.
 */
@Entity
@Table(name = "test_site_page")
public class TestSitePage extends TestPageBase {
}
