package dev.aquilacms.core.migrate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.aquilacms.core.AquilaStartupException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

class ModuleMigrationsTest {

    @Test
    void locationAndHistoryTable() {
        var migrations = new ModuleMigrations("demo-module");

        assertThat(migrations.location("h2")).isEqualTo("classpath:db/demo-module/h2");
        assertThat(migrations.location("postgresql")).isEqualTo("classpath:db/demo-module/postgresql");
        assertThat(migrations.historyTable("h2")).isEqualTo("DEMO_MODULE_FLYWAY_HISTORY");
        assertThat(migrations.historyTable("postgresql")).isEqualTo("demo_module_flyway_history");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"Demo Module", "", "a/b", "a_b"})
    void badNameIsRefused(String name) {
        assertThatThrownBy(() -> new ModuleMigrations(name))
                .isInstanceOf(AquilaStartupException.class)
                .hasMessageContaining("ModuleMigrations")
                .hasMessageContaining("\"" + name + "\"");
    }

    /** Its history table would be the CMS's own. */
    @Test
    void theCmsNameIsReserved() {
        assertThatThrownBy(() -> new ModuleMigrations("cms"))
                .isInstanceOf(AquilaStartupException.class)
                .hasMessageContaining("\"cms\"")
                .hasMessageContaining("cms_flyway_history")
                .hasMessageContaining("choose another name");
    }
}
