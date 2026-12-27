package com.example.coreapp.docs.replaced;

import com.example.coreapp.docs.base.AbstractDoc;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** The site's replacement for {@link com.example.coreapp.docs.base.DefaultDoc}. */
@Entity
@Table(name = "site_doc")
public class SiteDoc extends AbstractDoc {
}
