package com.example.coreapp.migrate.needshibernate;

import dev.aquilacms.core.migrate.ModuleMigrations;
import jakarta.persistence.EntityManagerFactory;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

/**
 * A module whose non-static {@code ModuleMigrations} method sits in a class that needs Hibernate. Hibernate waits for
 * the migrations and the migrations for this class, so it can never start.
 */
@SpringBootApplication
public class NeedsHibernateModuleApp {

    NeedsHibernateModuleApp(EntityManagerFactory entityManagerFactory) {
    }

    @Bean
    ModuleMigrations demoModuleMigrations() {
        return new ModuleMigrations("demo-module");
    }
}
