package com.example.coreapp.docs.extras;

import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.persistence.autoconfigure.EntityScan;

/**
 * The replaced-default site plus {@link Crate}. The scan names this package but not
 * {@code com.example.coreapp.docs.shared}, where Crate's mapped superclass lives.
 */
@SpringBootApplication
@EntityScan({"com.example.coreapp.docs.base", "com.example.coreapp.docs.module",
        "com.example.coreapp.docs.replaced", "com.example.coreapp.docs.extras"})
public class ExtrasDocsApp {
}
