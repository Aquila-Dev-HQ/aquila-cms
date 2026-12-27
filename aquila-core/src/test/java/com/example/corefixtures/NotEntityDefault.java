package com.example.corefixtures;

import dev.aquilacms.core.DefaultEntity;

/** Invalid: a default without {@code @Entity}. */
@DefaultEntity
public class NotEntityDefault extends AbstractThing {
}
