package com.example.corefixtures;

import dev.aquilacms.core.DefaultEntity;
import jakarta.persistence.Entity;

/** Invalid: the direct superclass is not an abstract {@code @MappedSuperclass}. */
@Entity
@DefaultEntity
public class BadBaseDefault extends PlainBase {
}
