package com.example.coreapp.gadgets.replaced;

import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.persistence.autoconfigure.EntityScan;

/** A site that replaces the default with {@link SiteGadget}. */
@SpringBootApplication
@EntityScan({"com.example.coreapp.gadgets.base", "com.example.coreapp.gadgets.replaced"})
public class ReplacedApp {
}
