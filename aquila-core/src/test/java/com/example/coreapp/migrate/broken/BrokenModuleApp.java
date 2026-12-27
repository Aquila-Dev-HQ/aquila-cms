package com.example.coreapp.migrate.broken;

import dev.aquilacms.core.migrate.ModuleMigrations;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

/** A module whose only migration fails. */
@SpringBootApplication
public class BrokenModuleApp {

    @Bean
    static ModuleMigrations brokenModuleMigrations() {
        return new ModuleMigrations("broken-module");
    }
}
