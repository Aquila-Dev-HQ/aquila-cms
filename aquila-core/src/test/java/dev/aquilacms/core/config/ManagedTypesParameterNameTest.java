package dev.aquilacms.core.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.orm.jpa.persistenceunit.PersistenceManagedTypes;

/**
 * Why the plan's parameter must be called {@code persistenceManagedTypes}: with two beans of that type and no
 * {@code @Primary}, Spring picks the one named like the parameter. Boot's own JPA setup uses that name, so Aquila
 * has to as well, or the two could read different lists.
 */
class ManagedTypesParameterNameTest {

    @Test
    void planParameterIsNamedLikeBoots() {
        Method plan = Arrays.stream(AquilaCoreAutoConfiguration.class.getMethods())
                .filter(m -> m.getName().equals("aquilaCoreRetargetPlan")).findFirst().orElseThrow();

        assertThat(plan.getParameters()[2].getName()).isEqualTo("persistenceManagedTypes");
    }

    @Test
    void springBreaksTheTieByParameterName() {
        try (var context = new AnnotationConfigApplicationContext(TwoLists.class)) {
            assertThat(context.getBean(Picked.class).names()).containsExactly("main");
        }
    }

    record Picked(List<String> names) {
    }

    @Configuration(proxyBeanMethods = false)
    static class TwoLists {

        @Bean
        PersistenceManagedTypes secondDatabaseTypes() {
            return PersistenceManagedTypes.of(List.of("second"), List.of());
        }

        @Bean
        PersistenceManagedTypes persistenceManagedTypes() {
            return PersistenceManagedTypes.of(List.of("main"), List.of());
        }

        /** The same shape as {@code aquilaCoreRetargetPlan}: an ObjectProvider asked with getIfUnique. */
        @Bean
        Picked picked(ObjectProvider<PersistenceManagedTypes> persistenceManagedTypes) {
            PersistenceManagedTypes list = persistenceManagedTypes.getIfUnique();
            return new Picked(list == null ? List.of() : list.getManagedClassNames());
        }
    }
}
