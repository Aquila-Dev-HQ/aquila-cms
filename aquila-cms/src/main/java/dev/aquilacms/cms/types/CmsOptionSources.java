package dev.aquilacms.cms.types;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;
import org.springframework.beans.factory.BeanFactory;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;

/** Asks the provider bean of an options field ({@code @CmsField(options = ...)}) for its current choices. */
public class CmsOptionSources {

    private final BeanFactory beanFactory;

    // Spring injects its own container here: the object that creates and holds the beans, and finds one by its class.
    public CmsOptionSources(BeanFactory beanFactory) {
        this.beanFactory = beanFactory;
    }

    /**
     * The names of the beans {@link #of} would have to choose from: one if {@code getBean} can answer, none if there is
     * no such bean, several if Spring would refuse because it can't choose. It repeats {@code getBean}'s rules (beans
     * hidden from injection give way, then the one {@code @Primary}, then the only one not {@code @Fallback}) on the
     * bean definitions, Spring's recipes, because {@code getBean} itself would create the provider, and at startup that
     * is too early.
     */
    public static List<String> candidates(ConfigurableListableBeanFactory beans, Class<?> provider) {
        List<String> names = List.of(beans.getBeanNamesForType(provider));
        if (names.size() > 1) {
            names = preferred(names,
                    name -> definition(beans, name).map(BeanDefinition::isAutowireCandidate).orElse(true));
        }
        if (names.size() > 1) {
            List<String> primary = names.stream()
                    .filter(name -> definition(beans, name).map(BeanDefinition::isPrimary).orElse(false)).toList();
            // Two @Primary beans are as undecidable as none, whatever else there is.
            names = primary.isEmpty() ? onlyNonFallback(beans, names) : primary;
        }
        return names;
    }

    /** The one bean that is not a {@code @Fallback}, if there is exactly one; otherwise all the names, undecided. */
    private static List<String> onlyNonFallback(ConfigurableListableBeanFactory beans, List<String> names) {
        List<String> regular = preferred(names,
                name -> !definition(beans, name).map(BeanDefinition::isFallback).orElse(false));
        return regular.size() == 1 ? regular : names;
    }

    /** The names that pass the test, or all of them if none does. */
    private static List<String> preferred(List<String> names, Predicate<String> test) {
        List<String> passing = names.stream().filter(test).toList();
        return passing.isEmpty() ? names : passing;
    }

    // Empty for an object handed to Spring ready-made, which has no definition and so no @Primary and the like.
    private static Optional<BeanDefinition> definition(ConfigurableListableBeanFactory beans, String name) {
        return beans.containsBeanDefinition(name) ? Optional.of(beans.getMergedBeanDefinition(name)) : Optional.empty();
    }

    /**
     * Value to label, in display order, for a field whose {@code optionsSource} is set. The bean is looked up by class
     * each time rather than injected up front, so a provider may itself use CMS services without creating a dependency
     * cycle at startup.
     */
    public Map<String, String> of(CmsFieldDescriptor f) {
        return new LinkedHashMap<>(beanFactory.getBean(f.optionsSource()).options());
    }
}
