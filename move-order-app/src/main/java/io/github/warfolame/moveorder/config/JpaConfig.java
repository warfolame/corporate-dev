package io.github.warfolame.moveorder.config;

import io.github.warfolame.moveorder.persistence.MoveOrderEntity;
import io.github.warfolame.moveorder.persistence.MoveOrderRepository;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

/**
 * Where JPA looks. {@link Application} lives in {@code config}, and Boot would only scan below it, so the
 * entity and the repository in {@code persistence} are named here. A class of its own (not annotations on
 * {@code Application}), so {@code @WebMvcTest} slices do not start JPA.
 */
@Configuration(proxyBeanMethods = false)
@EntityScan(basePackageClasses = MoveOrderEntity.class)
@EnableJpaRepositories(basePackageClasses = MoveOrderRepository.class)
public class JpaConfig {
}
