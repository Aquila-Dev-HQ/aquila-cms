package com.example.coreapp.docs.base;

import dev.aquilacms.core.DefaultEntity;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** The module's default: used unless a site entity extends {@link AbstractDoc}. */
@DefaultEntity
@Entity
@Table(name = "default_doc")
public class DefaultDoc extends AbstractDoc {
}
