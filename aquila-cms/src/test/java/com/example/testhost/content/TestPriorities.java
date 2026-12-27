package com.example.testhost.content;

import dev.aquilacms.cms.content.CmsOptions;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * The options of {@link TestTicket#getPriority()}. {@code @Component} makes it a bean (found by the test host's
 * component scan). Its options can be changed, so a test can show what happens to a stored value that stops
 * being offered; {@link #reset()} puts them back.
 */
@Component
public class TestPriorities implements CmsOptions {

    private volatile Map<String, String> options = defaults();

    @Override
    public Map<String, String> options() {
        return options;
    }

    public void onlyLow() {
        options = Map.of("low", "Low");
    }

    public void reset() {
        options = defaults();
    }

    private static Map<String, String> defaults() {
        Map<String, String> out = new LinkedHashMap<>();
        out.put("low", "Low");
        out.put("high", "High");
        return Collections.unmodifiableMap(out);
    }
}
