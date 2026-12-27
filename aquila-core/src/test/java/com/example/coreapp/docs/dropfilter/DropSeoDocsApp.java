package com.example.coreapp.docs.dropfilter;

import com.example.coreapp.docs.base.DefaultDoc;
import com.example.coreapp.docs.module.DocSeo;
import java.util.Set;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.context.annotation.Bean;
import org.springframework.orm.jpa.persistenceunit.ManagedClassNameFilter;

/**
 * A site whose own filter drops {@code DocSeo} besides the replaced default. {@code DocSeo} declares a base-typed
 * field itself, so Aquila's generated orm.xml would name it. The app has a package of its own, because
 * {@code @SpringBootApplication} would pick up another app's filter next to it.
 */
@SpringBootApplication
@EntityScan({"com.example.coreapp.docs.base", "com.example.coreapp.docs.module",
        "com.example.coreapp.docs.replaced"})
public class DropSeoDocsApp {

    private static final Set<String> DROPPED = Set.of(DefaultDoc.class.getName(), DocSeo.class.getName());

    @Bean
    static ManagedClassNameFilter hostEntityFilter() {
        return className -> !DROPPED.contains(className);
    }
}
