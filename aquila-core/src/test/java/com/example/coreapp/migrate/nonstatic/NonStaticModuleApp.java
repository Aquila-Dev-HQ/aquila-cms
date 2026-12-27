package com.example.coreapp.migrate.nonstatic;

import dev.aquilacms.core.migrate.ModuleMigrations;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

/** A module whose {@code ModuleMigrations} method is not static. Its class needs nothing, so that is fine. */
@SpringBootApplication
public class NonStaticModuleApp {

    @Bean
    ModuleMigrations demoModuleMigrations() {
        return new ModuleMigrations("demo-module");
    }
}
