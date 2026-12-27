package com.example.coreapp.gadgets.base;

import dev.aquilacms.core.Model;
import jakarta.persistence.MappedSuperclass;

/** The base a "module" ships: abstract, so it is never a table by itself. */
@MappedSuperclass
public abstract class AbstractGadget extends Model {
}
