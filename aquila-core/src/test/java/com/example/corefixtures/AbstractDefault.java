package com.example.corefixtures;

import dev.aquilacms.core.DefaultEntity;
import jakarta.persistence.Entity;

/** Invalid: an abstract default. */
@Entity
@DefaultEntity
public abstract class AbstractDefault extends AbstractThing {
}
