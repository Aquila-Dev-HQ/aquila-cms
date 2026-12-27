package com.example.coreapp.docs.hosttypes;

import com.example.coreapp.docs.module.DocNote;
import com.example.coreapp.docs.module.Rack;
import com.example.coreapp.docs.module.Shelf;
import com.example.coreapp.docs.replaced.SiteDoc;
import java.util.List;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.context.annotation.Bean;
import org.springframework.orm.jpa.persistenceunit.PersistenceManagedTypes;

/**
 * A site that lists its entities by hand, in a {@code PersistenceManagedTypes} bean, where Boot would otherwise
 * scan for them. It leaves out {@code DocSeo}, which declares a base-typed field, and {@code DefaultDoc}.
 * {@code @EntityScan} still names every package, so Aquila does see both.
 */
@SpringBootApplication
@EntityScan({"com.example.coreapp.docs.base", "com.example.coreapp.docs.module",
        "com.example.coreapp.docs.replaced"})
public class HostTypesDocsApp {

    @Bean
    static PersistenceManagedTypes hostManagedTypes() {
        return PersistenceManagedTypes.of(List.of(SiteDoc.class.getName(), Shelf.class.getName(),
                Rack.class.getName(), DocNote.class.getName()), List.of());
    }
}
