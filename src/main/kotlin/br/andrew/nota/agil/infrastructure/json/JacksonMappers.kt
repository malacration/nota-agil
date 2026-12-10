package br.andrew.nota.agil.infrastructure.json

import org.springframework.http.converter.HttpMessageConverters
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter
import tools.jackson.databind.DeserializationFeature
import tools.jackson.databind.MapperFeature
import tools.jackson.databind.cfg.DateTimeFeature
import tools.jackson.databind.cfg.MapperBuilder
import tools.jackson.databind.json.JsonMapper
import tools.jackson.module.kotlin.KotlinModule

/**
 * Mappers do Jackson 3 com o comportamento que o projeto tinha no Jackson 2 (Spring Boot 4.0.0-M1).
 *
 * O Jackson 3 mudou varios defaults: propriedades em ordem alfabetica, enum pelo toString(), erro ao
 * receber null num primitivo, nomes de getter pela regra do Java Beans... Sem isto o JSON da API e a
 * leitura das respostas do Qive, SoftExpert, sap-rovema e dealerlenium mudariam de forma silenciosa.
 * Toda criacao de mapper passa por aqui, partindo de [JsonMapper.Builder.configureForJackson2].
 */
object JacksonMappers {

    /** Builder com os defaults do Jackson 2 puro (o antigo `ObjectMapper()`). */
    fun jackson2Builder(): JsonMapper.Builder = jackson2(JsonMapper.builder())

    /**
     * Defaults do Jackson 2 em qualquer builder: as features de [MapperBuilder.configureForJackson2], os
     * nomes de getter do Jackson 2 ([Jackson2AccessorNaming]) e a escolha de construtor ([jackson2Creators]).
     */
    fun <B : MapperBuilder<*, B>> jackson2(builder: B): B =
        jackson2Creators(builder.configureForJackson2().accessorNaming(Jackson2AccessorNaming()))

    /**
     * O Jackson 3 passou a escolher um construtor com parametros mesmo quando a classe tem um sem
     * parametros (databind#5318), e o configureForJackson2() nao desfaz isso. Mantem o restante do
     * detector que ja estiver no builder.
     */
    fun <B : MapperBuilder<*, B>> jackson2Creators(builder: B): B = builder.constructorDetector(
        builder.baseSettings().constructorDetector.withAllowImplicitWithDefaultConstructor(false)
    )

    /** O antigo `jacksonObjectMapper()`: Jackson 2 puro com o modulo Kotlin. */
    fun kotlin(): JsonMapper = jackson2Builder().addModule(KotlinModule.Builder().build()).build()

    /**
     * Ajustes que o `Jackson2ObjectMapperBuilder` do Spring aplicava por cima do Jackson 2 puro. Era
     * o mapper dos conversores padrao de um `RestClient.builder()` (Qive, SoftExpert, sap-rovema,
     * dealerlenium).
     */
    fun springDefaults(builder: JsonMapper.Builder): JsonMapper.Builder = builder
        .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
        .disable(MapperFeature.DEFAULT_VIEW_INCLUSION)

    /**
     * Ajustes que o Spring Boot (3.x e 4.0.0-M1, ainda no Jackson 2) aplicava no ObjectMapper dele: os do
     * Spring mais datas e duracoes como texto. E o mapper do Spring MVC (respostas da API).
     */
    fun bootDefaults(builder: JsonMapper.Builder): JsonMapper.Builder = springDefaults(builder)
        .disable(DateTimeFeature.WRITE_DATES_AS_TIMESTAMPS, DateTimeFeature.WRITE_DURATIONS_AS_TIMESTAMPS)

    /**
     * Conversor JSON equivalente ao `MappingJackson2HttpMessageConverter` padrao do Spring 6. O construtor
     * com builder ainda registra os modulos achados no classpath (o Kotlin) e o mixin do ProblemDetail.
     */
    fun springHttpConverter(): JacksonJsonHttpMessageConverter =
        JacksonJsonHttpMessageConverter(springDefaults(jackson2Builder()))

    /**
     * Para `RestClient.builder().configureMessageConverters(JacksonMappers::clientConverters)`: conversores
     * padrao de um RestClient, so trocando o JSON por [springHttpConverter].
     */
    fun clientConverters(converters: HttpMessageConverters.ClientBuilder) {
        converters.withJsonConverter(springHttpConverter())
    }
}
