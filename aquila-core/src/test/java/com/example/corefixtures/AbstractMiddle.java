package com.example.corefixtures;

import jakarta.persistence.MappedSuperclass;

/** An abstract intermediate under the base: not a concrete entity, so never a replacement. */
@MappedSuperclass
public abstract class AbstractMiddle extends AbstractThing {
}
