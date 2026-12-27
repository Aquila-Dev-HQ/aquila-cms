package com.example.coreapp.gadgets.kept;

import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.persistence.autoconfigure.EntityScan;

/** A site with no replacement: the default must stay. {@code @EntityScan} names the "module" package explicitly. */
@SpringBootApplication
@EntityScan({"com.example.coreapp.gadgets.base", "com.example.coreapp.gadgets.kept"})
public class KeptApp {
}
