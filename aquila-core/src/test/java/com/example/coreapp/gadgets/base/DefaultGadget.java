package com.example.coreapp.gadgets.base;

import dev.aquilacms.core.DefaultEntity;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** The module's default: used unless a site entity extends {@link AbstractGadget}. */
@Entity
@Table(name = "default_gadget")
@DefaultEntity
public class DefaultGadget extends AbstractGadget {
}
