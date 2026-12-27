package com.example.coreapp.docs.kept;

import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.persistence.autoconfigure.EntityScan;

/** A site that keeps the module's {@code DefaultDoc}. {@code @EntityScan} names the "module" packages explicitly. */
@SpringBootApplication
@EntityScan({"com.example.coreapp.docs.base", "com.example.coreapp.docs.module"})
public class KeptDocsApp {
}
