package dev.aquilacms.cms.config;

import dev.aquilacms.cms.storage.LocalDiskMediaStorage;
import dev.aquilacms.cms.storage.MediaStorage;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

// proxyBeanMethods = false: skips the CGLIB proxy that makes @Bean-to-@Bean calls return singletons; not needed here.
/** Wires the default disk storage; a host can supply its own {@code MediaStorage} bean to replace it. */
@Configuration(proxyBeanMethods = false)
class MediaStorageConfiguration {

    // @ConditionalOnMissingBean: only create this bean when the host has not defined a MediaStorage of its own.
    @Bean
    @ConditionalOnMissingBean(MediaStorage.class)
    MediaStorage aquilaCmsMediaStorage(AquilaCmsProperties props) {
        return new LocalDiskMediaStorage(props.media().storagePath());
    }
}
