package com.example.coreapp.docs.hostfilter;

import com.example.coreapp.docs.base.DefaultDoc;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.context.annotation.Bean;
import org.springframework.orm.jpa.persistenceunit.ManagedClassNameFilter;

/**
 * A site with its own filter over the entity scan. Aquila's filter is declared {@code @ConditionalOnMissingBean},
 * so defining one here switches Aquila's off: Boot creates such a bean only if the application has none of that
 * type. The associations must then follow this filter.
 */
@SpringBootApplication
@EntityScan({"com.example.coreapp.docs.base", "com.example.coreapp.docs.module",
        "com.example.coreapp.docs.replaced"})
public class HostFilterDocsApp {

    /** {@code static} because Spring needs the filter early, before it creates this class (see Aquila's own). */
    @Bean
    static ManagedClassNameFilter hostEntityFilter() {
        return className -> !className.equals(DefaultDoc.class.getName());
    }
}
