package com.example.corefixtures;

import jakarta.persistence.Entity;

/** A second replacement, to provoke the "two replacements" failure. */
@Entity
public class OtherThing extends AbstractThing {
}
