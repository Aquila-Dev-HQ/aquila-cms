package dev.aquilacms.cms.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.testhost.TestHostApplication;
import dev.aquilacms.core.AquilaStartupException;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

/**
 * A module's own admin screens: the config response lists the bundles that modules declare. The "demo" bundle lives in
 * this module's test resources, another classpath root than the admin jar, as a real module's bundle would.
 */
class AdminPluginsIT {

    private static final String JS = "/cms/admin/plugins/demo/plugin.js";
    private static final String CSS = "/cms/admin/plugins/demo/plugin.css";

    /** What a module's auto-configuration does to offer its screens. */
    @TestConfiguration(proxyBeanMethods = false)
    static class DemoModule {
        @Bean
        AdminPlugin demoAdminPlugin() {
            return new AdminPlugin("demo");
        }
    }

    @Nested
    @SpringBootTest(classes = TestHostApplication.class)
    @Import(DemoModule.class)
    @AutoConfigureMockMvc
    class WithADeclaredPlugin {

        @Autowired MockMvc mvc;

        @Test
        void configListsADeclaredBundle() throws Exception {
            mvc.perform(get("/cms/api/admin/config"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.siteName").isString())
                    // The stylesheet first, so the screen is styled by the time the script registers it.
                    .andExpect(jsonPath("$.plugins", org.hamcrest.Matchers.contains(CSS, JS)));
        }

        @Test
        void bundleFilesAreServed() throws Exception {
            mvc.perform(get(JS))
                    .andExpect(status().isOk())
                    .andExpect(content().contentTypeCompatibleWith("text/javascript"));
            mvc.perform(get(CSS))
                    .andExpect(status().isOk())
                    .andExpect(content().contentTypeCompatibleWith("text/css"));
        }
    }

    /** The demo files are on the classpath here too; no bean declares them. */
    @Nested
    @SpringBootTest(classes = TestHostApplication.class)
    @AutoConfigureMockMvc
    class WithoutADeclaredPlugin {

        @Autowired MockMvc mvc;

        @Test
        void configHasAnEmptyListWithoutPlugins() throws Exception {
            mvc.perform(get("/cms/api/admin/config"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.plugins").isArray())
                    .andExpect(jsonPath("$.plugins").isEmpty());
        }

        @Test
        void undeclaredBundleOnTheClasspathIsNotListed() throws Exception {
            mvc.perform(get(JS)).andExpect(status().isOk());
            mvc.perform(get("/cms/api/admin/config"))
                    .andExpect(content().string(org.hamcrest.Matchers.not(
                            org.hamcrest.Matchers.containsString("plugins/demo"))));
        }
    }

    @Test
    void declaredNameWithoutAScriptIsAStartupError() {
        // A tiny throwaway context: if it fails to start, so does a real app, before its first request.
        new ApplicationContextRunner()
                .withBean(AdminPlugin.class, () -> new AdminPlugin("no-such-bundle"))
                .withUserConfiguration(AdminPlugins.class)
                .run(context -> assertThat(context).getFailure()
                        .rootCause()
                        .isInstanceOf(AquilaStartupException.class)
                        .hasMessageContaining("\"no-such-bundle\"")
                        .hasMessageContaining("META-INF/resources/cms/admin/plugins/no-such-bundle/plugin.js"));
    }

    /** Loading a script twice would register its screens twice. */
    @Test
    void twoBeansWithOneNameListTheFilesOnce() {
        new ApplicationContextRunner()
                .withBean("first", AdminPlugin.class, () -> new AdminPlugin("demo"))
                .withBean("second", AdminPlugin.class, () -> new AdminPlugin("demo"))
                .withUserConfiguration(AdminPlugins.class)
                .run(context -> assertThat(context.getBean(AdminPlugins.class).urls()).containsExactly(CSS, JS));
    }

    @Test
    void nameThatIsNotAFolderNameIsAStartupError() {
        assertThatThrownBy(() -> new AdminPlugin("../Demo"))
                .isInstanceOf(AquilaStartupException.class)
                .hasMessageContaining("../Demo");
    }
}
