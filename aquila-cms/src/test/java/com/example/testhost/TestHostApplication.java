package com.example.testhost;

import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Stand-in for a host site's main class. It lives outside dev.aquilacms.cms on purpose: component scanning starts at this
 * package, so the CMS must register itself via auto-configuration, exactly as it will in a real host.
 */
@SpringBootApplication
public class TestHostApplication {}
