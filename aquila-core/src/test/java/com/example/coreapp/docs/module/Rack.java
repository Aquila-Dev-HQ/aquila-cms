package com.example.coreapp.docs.module;

import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** The second entity inheriting {@link Labelled#getLabel()}; otherwise empty on purpose. */
@Entity
@Table(name = "rack")
public class Rack extends Labelled {
}
