package com.example.coreapp.docs.keepdefault;

import com.example.coreapp.docs.replaced.SiteDoc;
import dev.aquilacms.core.entity.DefaultEntityFilter;
import dev.aquilacms.core.entity.EntityCandidates;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.context.annotation.Bean;

/**
 * A site whose filter extends Aquila's and decides the opposite: it keeps {@code DefaultDoc} and drops
 * {@code SiteDoc}, although Aquila alone would let {@code SiteDoc} win.
 *
 * <p>It has a package of its own because {@code @SpringBootApplication} also searches its package for
 * configuration classes. Next to {@code HostFilterDocsApp}, each app would pick up the other's filter.
 */
@SpringBootApplication
@EntityScan({"com.example.coreapp.docs.base", "com.example.coreapp.docs.module",
        "com.example.coreapp.docs.replaced"})
public class KeepDefaultDocsApp {

    @Bean
    static DefaultEntityFilter hostEntityFilter(EntityCandidates candidates) {
        return new DefaultEntityFilter(candidates) {
            @Override
            public boolean matches(String className) {
                return !className.equals(SiteDoc.class.getName());
            }
        };
    }
}
