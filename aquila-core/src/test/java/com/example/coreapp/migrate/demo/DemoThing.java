package com.example.coreapp.migrate.demo;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;

/** Its table comes from {@code db/demo-module}, so Hibernate's {@code validate} fails if that has not run yet. */
@Entity
public class DemoThing {

    @Id
    private Long id;

    private String name;
}
