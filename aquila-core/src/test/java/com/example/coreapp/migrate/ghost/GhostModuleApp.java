package com.example.coreapp.migrate.ghost;

import dev.aquilacms.core.migrate.ModuleMigrations;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

/** A module that declares migrations and ships none: there is no {@code db/ghost} folder. */
@SpringBootApplication
public class GhostModuleApp {

    @Bean
    static ModuleMigrations ghostMigrations() {
        return new ModuleMigrations("ghost");
    }
}
