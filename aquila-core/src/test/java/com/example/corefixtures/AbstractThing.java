package com.example.corefixtures;

import jakarta.persistence.MappedSuperclass;

/** Plain fixture: the abstract base a module would ship. No JPA runs in the resolver test. */
@MappedSuperclass
public abstract class AbstractThing extends dev.aquilacms.core.Model {
}
