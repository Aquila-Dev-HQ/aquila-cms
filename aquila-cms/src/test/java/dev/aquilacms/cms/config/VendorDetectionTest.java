package dev.aquilacms.cms.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;

class VendorDetectionTest {

    // Mockito builds fake DataSource/Connection/metadata objects so no real database is needed.
    private DataSource dataSourceWithUrl(String url) throws Exception {
        DatabaseMetaData meta = mock(DatabaseMetaData.class);
        when(meta.getURL()).thenReturn(url);
        Connection connection = mock(Connection.class);
        when(connection.getMetaData()).thenReturn(meta);
        DataSource ds = mock(DataSource.class);
        when(ds.getConnection()).thenReturn(connection);
        return ds;
    }

    @Test
    void mysqlIsRejected() throws Exception {
        DataSource ds = dataSourceWithUrl("jdbc:mysql://localhost/x");
        assertThatThrownBy(() -> CmsMigrationConfiguration.CmsMigrator.detectVendor(ds))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Aquila CMS supports PostgreSQL and H2; detected mysql");
    }

    @Test
    void h2AndPostgresAreAccepted() throws Exception {
        assertThat(CmsMigrationConfiguration.CmsMigrator.detectVendor(dataSourceWithUrl("jdbc:h2:mem:x")))
                .isEqualTo("h2");
        assertThat(CmsMigrationConfiguration.CmsMigrator.detectVendor(
                        dataSourceWithUrl("jdbc:postgresql://localhost:5432/x")))
                .isEqualTo("postgresql");
    }
}
