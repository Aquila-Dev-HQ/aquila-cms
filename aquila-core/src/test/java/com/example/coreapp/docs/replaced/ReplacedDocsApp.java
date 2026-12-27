package com.example.coreapp.docs.replaced;

import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.persistence.autoconfigure.EntityScan;

/** A site that replaces {@code DefaultDoc} with {@link SiteDoc}; the module's classes are the same ones. */
@SpringBootApplication
@EntityScan({"com.example.coreapp.docs.base", "com.example.coreapp.docs.module",
        "com.example.coreapp.docs.replaced"})
public class ReplacedDocsApp {
}
