package com.example.coreapp.gadgets.unused;

import com.example.coreapp.gadgets.base.DefaultGadget;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.context.annotation.Bean;
import org.springframework.orm.jpa.persistenceunit.ManagedClassNameFilter;

/**
 * A site that scans a module's package but wants none of its entities: its filter drops the only entity under
 * {@code AbstractGadget}. Nothing it keeps points at a gadget, so it must start.
 */
@SpringBootApplication
@EntityScan({"com.example.coreapp.gadgets.base", "com.example.coreapp.plain"})
public class UnusedGadgetsApp {

    /** {@code static} because Spring needs the filter early, before it creates this class (see Aquila's own). */
    @Bean
    static ManagedClassNameFilter hostEntityFilter() {
        return className -> !className.equals(DefaultGadget.class.getName());
    }
}
