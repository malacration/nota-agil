package br.andrew.nota.agil.infrastructure.json

import org.springframework.boot.jackson.autoconfigure.JsonMapperBuilderCustomizer
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.core.Ordered
import org.springframework.core.annotation.Order

/**
 * O JsonMapper do Boot (respostas do Spring MVC e o ObjectMapper injetado, ex. QiveNfeReceivedParser)
 * com o comportamento do ObjectMapper do Boot 4.0.0-M1 (Jackson 2). Ver [JacksonMappers].
 */
@Configuration(proxyBeanMethods = false)
class JacksonConfig {

    /**
     * Antes do customizer padrao do Boot: propriedades `spring.jackson.*` continuam valendo por cima
     * dos defaults do Jackson 2.
     */
    @Bean
    @Order(Ordered.HIGHEST_PRECEDENCE)
    fun jackson2DefaultsCustomizer(): JsonMapperBuilderCustomizer = JsonMapperBuilderCustomizer {
        JacksonMappers.bootDefaults(JacksonMappers.jackson2(it))
    }

    /** O customizer padrao do Boot redefine o detector de construtor; reaplica so essa parte no fim. */
    @Bean
    @Order(Ordered.LOWEST_PRECEDENCE)
    fun jackson2CreatorsCustomizer(): JsonMapperBuilderCustomizer = JsonMapperBuilderCustomizer {
        JacksonMappers.jackson2Creators(it)
    }
}
