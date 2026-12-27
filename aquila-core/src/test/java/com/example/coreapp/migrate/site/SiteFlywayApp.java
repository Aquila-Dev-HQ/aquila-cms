package com.example.coreapp.migrate.site;

import dev.aquilacms.core.migrate.ModuleMigrations;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

/** A site with its own Flyway ({@code db/demo-site}) and a module whose table references one of the site's. */
@SpringBootApplication
public class SiteFlywayApp {

    @Bean
    static ModuleMigrations siteUsingModuleMigrations() {
        return new ModuleMigrations("site-using-module");
    }
}
