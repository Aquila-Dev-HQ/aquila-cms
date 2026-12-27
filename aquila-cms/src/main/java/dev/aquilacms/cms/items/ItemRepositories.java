package dev.aquilacms.cms.items;

import dev.aquilacms.cms.types.CmsTypeDescriptor;
import dev.aquilacms.core.Model;
import jakarta.persistence.EntityManager;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.data.jpa.repository.support.SimpleJpaRepository;

/**
 * One Spring Data repository per content entity, made by hand. This is the repository a site would otherwise write
 * ({@code interface PostRepository extends JpaRepository<Post, Long>, JpaSpecificationExecutor<Post>}, which Spring
 * implements with {@code SimpleJpaRepository}); the CMS does not know the site's entity classes at compile time, so
 * it creates the same implementation itself, once per class.
 */
public class ItemRepositories {

    private final EntityManager em;
    private final Map<Class<?>, SimpleJpaRepository<Model, Long>> cache = new ConcurrentHashMap<>();

    public ItemRepositories(EntityManager em) {
        this.em = em;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    public SimpleJpaRepository<Model, Long> forType(CmsTypeDescriptor t) {
        return cache.computeIfAbsent(t.entityClass(), c -> new SimpleJpaRepository(c, em));
    }
}
