package com.example.coreapp.migrate.misnamed;

import dev.aquilacms.core.migrate.ModuleMigrations;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

/** A module whose only migration file has a name Flyway would skip. */
@SpringBootApplication
public class MisnamedModuleApp {

    @Bean
    static ModuleMigrations misnamedModuleMigrations() {
        return new ModuleMigrations("misnamed-module");
    }
}
