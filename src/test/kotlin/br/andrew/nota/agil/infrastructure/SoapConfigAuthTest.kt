package br.andrew.nota.agil.infrastructure

import br.andrew.wsdl.document.DeleteDocumentRequestType
import br.andrew.wsdl.workflow.NewWorkflowRequestType
import com.sun.net.httpserver.HttpServer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.net.InetSocketAddress
import java.util.Base64
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Prova, contra um servidor HTTP local (sem chamar o SoftExpert real), qual `Authorization`
 * os stubs Axis de workflow e documento enviam em cada modo.
 */
class SoapConfigAuthTest {

    private data class Captured(val path: String, val authorization: List<String>)

    private lateinit var server: HttpServer
    private val requests = CopyOnWriteArrayList<Captured>()
    private val host get() = "http://127.0.0.1:${server.address.port}"

    @BeforeEach
    fun start() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            exchange.requestBody.readAllBytes()
            requests += Captured(exchange.requestURI.path, exchange.requestHeaders["Authorization"].orEmpty())
            val body = """<?xml version="1.0" encoding="UTF-8"?>
                <soapenv:Envelope xmlns:soapenv="http://schemas.xmlsoap.org/soap/envelope/"><soapenv:Body>
                <soapenv:Fault><faultcode>soapenv:Server</faultcode><faultstring>teste</faultstring></soapenv:Fault>
                </soapenv:Body></soapenv:Envelope>""".toByteArray()
            exchange.responseHeaders.add("Content-Type", "text/xml; charset=UTF-8")
            exchange.sendResponseHeaders(500, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.start()
    }

    @AfterEach
    fun stop() = server.stop(0)

    private fun config(authorization: String, user: String = "", password: String = "") =
        SoapConfig(SoftExpertEnvrioment(host, user, password, authorization))

    private fun callBoth(config: SoapConfig) {
        assertThrows<Exception> { config.workFlowBinding().newWorkflow(NewWorkflowRequestType("P", "T", "U")) }
        assertThrows<Exception> { config.documentBinding().deleteDocument(DeleteDocumentRequestType("C", "D", "U", "J")) }
    }

    @Test
    fun `com API Key os stubs enviam um unico Authorization com a chave crua e sem Basic`() {
        callBoth(config(authorization = "  chave-de-teste.jwt  ", user = "usuario", password = "senha"))

        assertEquals(
            listOf("/apigateway/se/ws/wf_ws.php", "/apigateway/se/ws/dc_ws.php"),
            requests.map { it.path },
        )
        requests.forEach { assertEquals(listOf("chave-de-teste.jwt"), it.authorization, it.path) }
    }

    @Test
    fun `sem API Key os stubs mantem HTTP Basic`() {
        callBoth(config(authorization = "", user = "usuario", password = "senha"))

        val basic = "Basic " + Base64.getEncoder().encodeToString("usuario:senha".toByteArray())
        assertEquals(
            listOf("/apigateway/se/ws/wf_ws.php", "/apigateway/se/ws/dc_ws.php"),
            requests.map { it.path },
        )
        requests.forEach { assertEquals(listOf(basic), it.authorization, it.path) }
    }

    @Test
    fun `API Key em branco equivale a ausente`() {
        callBoth(config(authorization = "   ", user = "usuario", password = "senha"))

        requests.forEach { assertTrue(it.authorization.single().startsWith("Basic "), it.path) }
    }

    @Test
    fun `API Key com quebra de linha falha na inicializacao`() {
        assertThrows<IllegalArgumentException> { config(authorization = "abc\r\nX-Injetado: 1") }
    }
}
