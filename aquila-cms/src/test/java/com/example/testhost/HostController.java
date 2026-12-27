package com.example.testhost;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** A page owned by the "host site", used to prove the CMS security does not touch URLs outside /cms/**. */
@RestController
public class HostController {

    @GetMapping("/host/hello")
    public String hello() {
        return "hello";
    }

    @PostMapping("/host/echo")
    public String echo(@RequestBody String body) {
        return body;
    }

    @GetMapping("/host/boom")
    public String boom() {
        throw new IllegalStateException("host failure");
    }
}
