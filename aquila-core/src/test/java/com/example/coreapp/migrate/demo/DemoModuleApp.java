package com.example.coreapp.migrate.demo;

import dev.aquilacms.core.migrate.ModuleMigrations;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

/** A site with one module that ships migrations. */
@SpringBootApplication
public class DemoModuleApp {

    @Bean
    static ModuleMigrations demoModuleMigrations() {
        return new ModuleMigrations("demo-module");
    }
}
