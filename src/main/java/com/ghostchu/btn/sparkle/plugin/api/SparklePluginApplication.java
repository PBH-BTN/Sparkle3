package com.ghostchu.btn.sparkle.plugin.api;

import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.AliasFor;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Convenience meta-annotation for {@link SparklePlugin} main classes.
 * Enables Spring {@link Configuration} and {@link ComponentScan} within the plugin's
 * isolated child {@code ApplicationContext} so {@code @Service}, {@code @Component},
 * {@code @Repository}, {@code @Bean}, {@code @Autowired}, {@code @Value},
 * {@code @Transactional}, {@code @PostConstruct}, and {@code @PreDestroy} work seamlessly
 * alongside Sparkle3 host beans.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@Configuration
@ComponentScan
public @interface SparklePluginApplication {
    /**
     * Optional base packages to scan. Defaults to the package of the annotated plugin class.
     */
    @AliasFor(annotation = ComponentScan.class, attribute = "basePackages")
    String[] scanBasePackages() default {};
}
