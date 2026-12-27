package com.example.coreapp.migrate.two;

import dev.aquilacms.core.migrate.ModuleMigrations;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

/** Two modules, declared in the opposite order to their names: only sorting by name runs demo-module first. */
@SpringBootApplication
public class TwoModulesApp {

    @Bean
    static ModuleMigrations otherModuleMigrations() {
        return new ModuleMigrations("other-module");
    }

    @Bean
    static ModuleMigrations demoModuleMigrations() {
        return new ModuleMigrations("demo-module");
    }
}
