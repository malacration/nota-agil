package br.andrew.nota.agil.infrastructure.json

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.springframework.boot.autoconfigure.AutoConfigurations
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration
import org.springframework.boot.test.context.runner.ApplicationContextRunner
import org.springframework.http.HttpMethod
import org.springframework.http.MediaType
import org.springframework.test.web.client.MockRestServiceServer
import org.springframework.test.web.client.match.MockRestRequestMatchers.content
import org.springframework.test.web.client.match.MockRestRequestMatchers.method
import org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess
import org.springframework.web.client.RestClient
import tools.jackson.databind.json.JsonMapper
import java.time.Instant
import java.util.Date

/**
 * Trava o comportamento do Jackson 2 (Boot 4.0.0-M1) nos mappers do Jackson 3. Os valores esperados
 * foram conferidos contra o Jackson 2 real antes da migracao.
 */
class JacksonMappersCompatTest {

    /** Getter com maiusculas seguidas (como nos modelos do Qive: nCT, xNome) e campo extra calculado. */
    class Modelo(val nCT: String, val quantidade: Int, val quando: Instant, val data: Date, val tipo: Tipo) {
        fun getXNome(): String = "nome"
    }

    enum class Tipo { A, B; override fun toString() = "tipo-${name.lowercase()}" }

    data class Resposta(val total: Int = 0, val nome: String? = null)

    private val modelo = Modelo("123", 2, Instant.ofEpochSecond(1700000000), Date(1700000000000), Tipo.B)

    private fun bootMapper(): JsonMapper {
        var mapper: JsonMapper? = null
        ApplicationContextRunner().withConfiguration(AutoConfigurations.of(JacksonAutoConfiguration::class.java))
            .withUserConfiguration(JacksonConfig::class.java)
            .run { mapper = it.getBean(JsonMapper::class.java) }
        return mapper!!
    }

    @Test
    fun `JsonMapper do Boot (respostas do MVC) escreve como o ObjectMapper do Boot no Jackson 2`() {
        val mapper = bootMapper()
        assertEquals(
            """{"quantidade":2,"quando":"2023-11-14T22:13:20Z","data":"2023-11-14T22:13:20.000+00:00","tipo":"B","nct":"123","xnome":"nome"}""",
            mapper.writeValueAsString(modelo))
        // Desconhecida ignorada e null num primitivo vira o default (Jackson 2), sem erro.
        assertEquals(Resposta(0, "x"), mapper.readValue("""{"total":null,"nome":"x","extra":1}""", Resposta::class.java))
    }

    /**
     * No Jackson 2 o jacksonObjectMapper() (sem jsr310) recusava java.time; no Jackson 3 o suporte e nativo
     * e segue WRITE_DATES_AS_TIMESTAMPS do Jackson 2 (unico ganho em relacao ao comportamento antigo).
     */
    @Test
    fun `mapper kotlin e o antigo jacksonObjectMapper`() {
        val mapper = JacksonMappers.kotlin()
        assertEquals(
            """{"quantidade":2,"quando":1700000000.000000000,"data":1700000000000,"tipo":"B","nct":"123","xnome":"nome"}""",
            mapper.writeValueAsString(modelo))
        assertEquals(Resposta(0, "x"), mapper.readValue("""{"total":null,"nome":"x"}""", Resposta::class.java))
    }

    @Test
    fun `RestClient com clientConverters envia e le JSON como o RestClient do Spring 6`() {
        val builder = RestClient.builder().configureMessageConverters(JacksonMappers::clientConverters)
        val server = MockRestServiceServer.bindTo(builder).build()
        server.expect(method(HttpMethod.POST))
            .andExpect(content().string(
                """{"quantidade":2,"quando":1700000000.000000000,"data":1700000000000,"tipo":"B","nct":"123","xnome":"nome"}"""))
            .andRespond(withSuccess("""{"total":null,"nome":"x","desconhecido":true}""", MediaType.APPLICATION_JSON))
        val resposta = builder.build().post().uri("https://exemplo.invalid/x").contentType(MediaType.APPLICATION_JSON)
            .body(modelo).retrieve().body(Resposta::class.java)
        assertEquals(Resposta(0, "x"), resposta)
        server.verify()
    }

    @Test
    fun `asTextJackson2 reproduz o asText do Jackson 2`() {
        val no = JacksonMappers.kotlin().readTree("""{"s":" a ","n":12.5,"b":true,"nulo":null,"o":{"x":1},"l":[1]}""")
        assertEquals(" a ", no.path("s").asTextJackson2())
        assertEquals("12.5", no.path("n").asTextJackson2())
        assertEquals("true", no.path("b").asTextJackson2())
        assertEquals("null", no.path("nulo").asTextJackson2())
        assertEquals("", no.path("o").asTextJackson2())
        assertEquals("", no.path("l").asTextJackson2())
        assertEquals("", no.path("ausente").asTextJackson2())
    }
}
