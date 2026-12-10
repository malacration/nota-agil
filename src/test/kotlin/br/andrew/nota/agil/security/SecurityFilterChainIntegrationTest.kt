package br.andrew.nota.agil.security

import br.andrew.nota.agil.controllers.AuthConfigController
import br.andrew.nota.agil.controllers.CacheFiliaisController
import br.andrew.nota.agil.controllers.CompanysController
import br.andrew.nota.agil.controllers.ConsultaErpController
import br.andrew.nota.agil.controllers.IndexController
import br.andrew.nota.agil.controllers.JobStateController
import br.andrew.nota.agil.controllers.NotasErpController
import br.andrew.nota.agil.controllers.PdfController
import br.andrew.nota.agil.controllers.PerfilController
import br.andrew.nota.agil.controllers.ScheduleController
import br.andrew.nota.agil.controllers.SoftExpertUsuarioController
import br.andrew.nota.agil.controllers.TasksController
import br.andrew.nota.agil.controllers.WorkflowController
import br.andrew.nota.agil.controllers.handler.ControllerAdviceAccessDeniedHandler
import br.andrew.nota.agil.controllers.handler.ControllerAdviceExceptionHandler
import br.andrew.nota.agil.controllers.handler.SoftExpertConsultaExceptionHandler
import br.andrew.nota.agil.erp.CatalogoConsultaErp
import br.andrew.nota.agil.model.erp.Erp
import br.andrew.nota.agil.infrastructure.json.JacksonConfig
import br.andrew.nota.agil.infrastructure.security.CorsConfig
import br.andrew.nota.agil.infrastructure.security.SecurityWebConf
import br.andrew.nota.agil.infrastructure.security.SegurancaDesativada
import br.andrew.nota.agil.infrastructure.security.keycloak.KeycloakJwksProvider
import br.andrew.nota.agil.infrastructure.security.keycloak.KeycloakJwtService
import br.andrew.nota.agil.infrastructure.security.keycloak.KeycloakProperties
import br.andrew.nota.agil.model.Company
import br.andrew.nota.agil.qive.infrastructure.QiveNfeReceivedClient
import br.andrew.nota.agil.qive.interfaces.QiveApiClient
import br.andrew.nota.agil.repository.CompanyRepository
import br.andrew.nota.agil.repository.JobStateRepository
import br.andrew.nota.agil.repository.TaskRepository
import br.andrew.nota.agil.services.ConsultaErpService
import br.andrew.nota.agil.services.DynamicScheduler
import br.andrew.nota.agil.services.EntradaCacheFiliais
import br.andrew.nota.agil.services.ErpNotasDisponivel
import br.andrew.nota.agil.services.FiliaisErpService
import br.andrew.nota.agil.services.FiliaisUsuarioService
import br.andrew.nota.agil.services.NotasErpService
import br.andrew.nota.agil.services.TaskService
import br.andrew.nota.agil.softexpert.infrastructure.interfaces.SoftexpertApiClient
import br.andrew.nota.agil.softexpert.service.SoftExpertConsultaService
import br.andrew.nota.agil.softexpert.service.WorkFlowService
import io.jsonwebtoken.Jwts
import org.hamcrest.Matchers.containsString
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.anyString
import org.mockito.Mockito.`when`
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.SpringBootConfiguration
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest
import org.springframework.context.annotation.Import
import org.springframework.data.domain.PageImpl
import org.springframework.data.mongodb.core.MongoTemplate
import org.springframework.http.HttpHeaders
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.header
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.time.Duration
import java.time.Instant
import java.util.Date

/**
 * Regras de acesso do Spring Security 7 pela cadeia de filtros REAL (SecurityWebConf + filtro do Keycloak +
 * CORS) e pelos controllers REAIS, com o Spring MVC e o JsonMapper configurados pelo Boot (slice
 * @WebMvcTest). So os servicos/repositorios atras dos controllers sao mocks; a chave publica do realm vem
 * de um par gerado no teste. Complementa o KeycloakSecurityTest (controllers sinteticos).
 */
@WebMvcTest
class SecurityFilterChainIntegrationTest {

    @SpringBootConfiguration
    @Import(
        SecurityWebConf::class, CorsConfig::class, KeycloakJwtService::class, KeycloakProperties::class,
        SegurancaDesativada::class, JacksonConfig::class,
        ControllerAdviceAccessDeniedHandler::class, ControllerAdviceExceptionHandler::class,
        SoftExpertConsultaExceptionHandler::class,
        AuthConfigController::class, CompanysController::class, ConsultaErpController::class,
        IndexController::class, JobStateController::class, NotasErpController::class, PdfController::class,
        PerfilController::class, CacheFiliaisController::class, ScheduleController::class,
        SoftExpertUsuarioController::class, TasksController::class, WorkflowController::class,
    )
    class App

    @Autowired lateinit var mvc: MockMvc
    @Autowired lateinit var keycloak: KeycloakProperties

    @MockitoBean lateinit var jwks: KeycloakJwksProvider
    @MockitoBean lateinit var companies: CompanyRepository
    @MockitoBean lateinit var tasks: TaskRepository
    @MockitoBean lateinit var jobStates: JobStateRepository
    @MockitoBean lateinit var mongo: MongoTemplate
    @MockitoBean lateinit var qive: QiveApiClient
    @MockitoBean lateinit var qiveNfe: QiveNfeReceivedClient
    @MockitoBean lateinit var catalogo: CatalogoConsultaErp
    @MockitoBean lateinit var filiaisErp: FiliaisErpService
    @MockitoBean lateinit var consultas: ConsultaErpService
    @MockitoBean lateinit var notas: NotasErpService
    @MockitoBean lateinit var filiais: FiliaisUsuarioService
    @MockitoBean lateinit var scheduler: DynamicScheduler
    @MockitoBean lateinit var taskService: TaskService
    @MockitoBean lateinit var workflow: WorkFlowService
    @MockitoBean lateinit var softexpert: SoftexpertApiClient
    @MockitoBean lateinit var seConsulta: SoftExpertConsultaService

    @BeforeEach
    fun dados() {
        `when`(jwks.chave(anyString())).thenReturn(pair.public)
        `when`(companies.findAll()).thenReturn(listOf(Company("12345678000190", "Empresa teste", Erp.SAP)))
        `when`(notas.erps()).thenReturn(listOf(ErpNotasDisponivel(Erp.SAP, "SAP", true, true, true, null)))
        `when`(consultas.listar(0, 20, null, null)).thenReturn(PageImpl(emptyList()))
        `when`(filiais.ttl()).thenReturn(Duration.ofHours(12))
        `when`(filiais.entradas()).thenReturn(listOf(
            EntradaCacheFiliais("usuario.teste", Erp.SAP, 2, INSTANTE, INSTANTE.plusSeconds(60))))
    }

    @Test
    fun `sem token so a configuracao publica e o preflight passam`() {
        mvc.perform(get("/auth/config")).andExpect(status().isOk)
            .andExpect(jsonPath("$.mode").value("keycloak"))
            .andExpect(jsonPath("$.keycloak.clientId").value("nota-agil"))
        mvc.perform(options("/companys").header(HttpHeaders.ORIGIN, "http://localhost:4200")
            .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET"))
            .andExpect(status().isOk)
            .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "http://localhost:4200"))
        for (rota in ROTAS_ADMIN + ROTAS_OPERADOR + ROTAS_INTEGRACAO)
            mvc.perform(get(rota)).andExpect(status().isUnauthorized)
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
                .andExpect(jsonPath("$.mensagem").value(containsString("Keycloak")))
    }

    @Test
    fun `token invalido recebe 401 mesmo em rota publica de dados`() {
        val outro = token(outraChave = true)
        for (rota in ROTAS_ADMIN + ROTAS_OPERADOR + ROTAS_INTEGRACAO)
            mvc.perform(get(rota).bearer(outro)).andExpect(status().isUnauthorized)
        mvc.perform(get("/companys").header(HttpHeaders.AUTHORIZATION, "Basic dXNlcjpwYXNz"))
            .andExpect(status().isUnauthorized)
    }

    @Test
    fun `admin alcanca todas as rotas e a resposta usa o JsonMapper do Boot`() {
        val admin = token(roles = listOf("admin"))
        for (rota in ROTAS_ADMIN + ROTAS_OPERADOR + ROTAS_INTEGRACAO)
            mvc.perform(get(rota).bearer(admin)).andExpect(status().isOk)
        // Mesmo formato do Boot 4.0.0-M1 (Jackson 2): Instant ISO, Duration como texto, ordem de declaracao.
        mvc.perform(get("/admin/cache-filiais").bearer(admin)).andExpect(status().isOk)
            .andExpect(jsonPath("$.ttl").value("PT12H"))
            .andExpect(jsonPath("$.entradas[0].carregadoEm").value("2023-11-14T22:13:20Z"))
            .andExpect(jsonPath("$.entradas[0].erp").value("SAP"))
        mvc.perform(get("/companys").bearer(admin))
            .andExpect(jsonPath("$[0].cnpj").value("12345678000190"))
            .andExpect(jsonPath("$[0].vinculadoQive").value(true))
        mvc.perform(get("/me").bearer(admin)).andExpect(jsonPath("$.perfil").value("ADMIN"))
    }

    @Test
    fun `operador so alcanca notas ERP e o proprio perfil`() {
        val operador = token(roles = listOf("operador"))
        for (rota in ROTAS_OPERADOR)
            mvc.perform(get(rota).bearer(operador)).andExpect(status().isOk)
        mvc.perform(get("/me").bearer(operador)).andExpect(jsonPath("$.perfil").value("OPERADOR"))
        mvc.perform(delete("/me/cache-filiais").bearer(operador)).andExpect(status().isOk)
        for (rota in ROTAS_ADMIN + ROTAS_INTEGRACAO)
            mvc.perform(get(rota).bearer(operador)).andExpect(status().isForbidden)
                .andExpect(jsonPath("$.mensagem").value(containsString("perfil")))
        mvc.perform(delete("/admin/cache-filiais").bearer(operador)).andExpect(status().isForbidden)
    }

    @Test
    fun `service account de integracao so alcanca integracoes mesmo com roles humanas`() {
        keycloak.allowedClientIds = setOf("nota-agil-integracao")
        try {
            val integracao = token(client = "nota-agil-integracao", roles = listOf("admin", "operador"))
            for (rota in ROTAS_INTEGRACAO)
                mvc.perform(get(rota).bearer(integracao)).andExpect(status().isOk)
            for (rota in ROTAS_ADMIN + ROTAS_OPERADOR)
                mvc.perform(get(rota).bearer(integracao)).andExpect(status().isForbidden)
            // Client fora de allowed-client-ids e recusado na validacao do token.
            mvc.perform(get("/integracoes/erp/consultas").bearer(token(client = "outro-client")))
                .andExpect(status().isUnauthorized)
        } finally {
            keycloak.allowedClientIds = emptySet()
        }
    }

    @Test
    fun `usuario sem perfil recebe 403 em todas as rotas`() {
        val semPerfil = token(roles = listOf("outra"))
        for (rota in ROTAS_ADMIN + ROTAS_OPERADOR + ROTAS_INTEGRACAO)
            mvc.perform(get(rota).bearer(semPerfil)).andExpect(status().isForbidden)
    }

    @Test
    fun `variacoes de caminho nao levam operador ou integracao a rotas de admin`() {
        keycloak.allowedClientIds = setOf("nota-agil-integracao")
        try {
            val operador = token(roles = listOf("operador"))
            val integracao = token(client = "nota-agil-integracao", roles = emptyList())
            val variacoes = listOf(
                "/companys/", "//companys", "/COMPANYS", "/companys;x=1", "/companys%2F",
                "/me/../companys", "/me/%2e%2e/companys", "/me%2F..%2Fcompanys", "/me/..;/companys",
                "/erp/notas-entrada/../../companys", "/erp/notas-entrada/%2e%2e/%2e%2e/admin/cache-filiais",
                "/integracoes/../companys", "/integracoes/%2e%2e/admin/cache-filiais", "/./companys",
                "/admin/cache-filiais/", "/admin//cache-filiais", "/tasks;jsessionid=1",
            )
            for (jwt in listOf(operador, integracao))
                for (rota in variacoes) {
                    val resposta = mvc.perform(get(rota).bearer(jwt)).andReturn().response
                    assertNotEquals(200, resposta.status, "$rota nao pode responder 200 sem perfil admin")
                    assertTrue(resposta.status in setOf(400, 401, 403, 404), "$rota respondeu ${resposta.status}")
                }
        } finally {
            keycloak.allowedClientIds = emptySet()
        }
    }

    private fun MockHttpServletRequestBuilder.bearer(jwt: String) = header(HttpHeaders.AUTHORIZATION, "Bearer $jwt")

    private fun token(roles: List<String> = listOf("admin"), client: String = keycloak.clientId, outraChave: Boolean = false): String =
        Jwts.builder().header().keyId("chave-1").and()
            .issuer(keycloak.issuer()).subject("usuario-1")
            .claim("preferred_username", "usuario.teste").claim("typ", "Bearer").claim("azp", client)
            .claim("realm_access", mapOf("roles" to roles))
            .expiration(Date.from(Instant.now().plusSeconds(300)))
            .signWith(if (outraChave) otherPair.private else pair.private, Jwts.SIG.RS256).compact()

    companion object {
        private val pair = Jwts.SIG.RS256.keyPair().build()
        private val otherPair = Jwts.SIG.RS256.keyPair().build()
        private val INSTANTE: Instant = Instant.ofEpochSecond(1700000000)

        // Rotas so de admin (anyRequest().hasRole(admin)).
        val ROTAS_ADMIN = listOf("/companys", "/admin/cache-filiais")
        // /me, /me/(tudo) e /erp/notas-entrada/(tudo): admin e operador.
        val ROTAS_OPERADOR = listOf("/me", "/erp/notas-entrada/erps")
        // /integracoes/(tudo): integracao e admin.
        val ROTAS_INTEGRACAO = listOf("/integracoes/erp/consultas")
    }
}
