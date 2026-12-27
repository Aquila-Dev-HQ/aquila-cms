package com.example.coreapp.docs.hostemf;

import java.util.Map;
import javax.sql.DataSource;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.context.annotation.Bean;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;

/**
 * A site that sets up JPA itself. Boot's JPA setup steps aside when it finds this bean, and with it goes the
 * step that would hand Aquila's plan to Hibernate. {@code @EntityScan} is still here so that Aquila does make a
 * plan: the case under test is a plan that exists and never arrives.
 */
@SpringBootApplication
@EntityScan({"com.example.coreapp.docs.base", "com.example.coreapp.docs.module"})
public class HostEmfDocsApp {

    @Bean
    LocalContainerEntityManagerFactoryBean entityManagerFactory(DataSource dataSource) {
        var factory = new LocalContainerEntityManagerFactoryBean();
        factory.setDataSource(dataSource);
        factory.setPackagesToScan("com.example.coreapp.docs.base", "com.example.coreapp.docs.module");
        factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
        factory.setJpaPropertyMap(Map.of("hibernate.hbm2ddl.auto", "create-drop"));
        return factory;
    }
}
