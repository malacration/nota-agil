package br.andrew.nota.agil.infrastructure

import br.andrew.wsdl.document.DeleteDocumentRequestType
import br.andrew.wsdl.workflow.NewWorkflowRequestType
import ch.qos.logback.classic.Level
import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import com.sun.net.httpserver.HttpServer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.slf4j.LoggerFactory
import java.net.InetSocketAddress
import java.util.Base64

/**
 * Com DEBUG ligado no root e em `org.apache.axis`, nenhuma credencial enviada pelos stubs Axis
 * (API Key ou HTTP Basic) pode aparecer no log.
 */
class SoapConfigLogLeakTest {

    private val key = "chave-sintetica-NAO-LOGAR-7f3a9c"
    private val user = "usuario-sintetico"
    private val password = "senha-sintetica-NAO-LOGAR"
    private val basic = Base64.getEncoder().encodeToString("$user:$password".toByteArray())

    private lateinit var server: HttpServer
    private val root = LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME) as Logger
    private val loggers = listOf(
        root,
        LoggerFactory.getLogger("org.apache.axis") as Logger,
        LoggerFactory.getLogger("org.apache.axis.transport.http.HTTPSender") as Logger,
    )
    private val previous = loggers.associateWith { it.level }
    private val appender = ListAppender<ILoggingEvent>()
    private val headers = mutableListOf<List<String>>()

    @BeforeEach
    fun start() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            exchange.requestBody.readAllBytes()
            synchronized(headers) { headers += exchange.requestHeaders["Authorization"].orEmpty() }
            val body = """<?xml version="1.0" encoding="UTF-8"?>
                <soapenv:Envelope xmlns:soapenv="http://schemas.xmlsoap.org/soap/envelope/"><soapenv:Body>
                <soapenv:Fault><faultcode>soapenv:Server</faultcode><faultstring>teste</faultstring></soapenv:Fault>
                </soapenv:Body></soapenv:Envelope>""".toByteArray()
            exchange.responseHeaders.add("Content-Type", "text/xml; charset=UTF-8")
            exchange.sendResponseHeaders(500, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.start()
        loggers.forEach { it.level = Level.TRACE }
        appender.start()
        root.addAppender(appender)
    }

    @AfterEach
    fun stop() {
        root.detachAppender(appender)
        previous.forEach { (logger, level) -> logger.level = level }
        server.stop(0)
    }

    private fun callBoth(authorization: String) {
        val config = SoapConfig(SoftExpertEnvrioment("http://127.0.0.1:${server.address.port}", user, password, authorization))
        assertThrows<Exception> { config.workFlowBinding().newWorkflow(NewWorkflowRequestType("P", "T", "U")) }
        assertThrows<Exception> { config.documentBinding().deleteDocument(DeleteDocumentRequestType("C", "D", "U", "J")) }
    }

    private fun logged(): String = appender.list.joinToString("\n") { e ->
        e.formattedMessage + (e.throwableProxy?.let { "\n" + it.message } ?: "")
    }

    private fun assertCaptured() {
        // Sanidade: a captura funciona e o Axis realmente registrou DEBUG durante as chamadas.
        assertTrue(appender.list.any { it.loggerName.startsWith("org.apache.axis") && it.level == Level.DEBUG }, logged())
        assertEquals(2, headers.size)
    }

    @Test
    fun `API Key nunca aparece no log com DEBUG ligado`() {
        callBoth(key)

        assertCaptured()
        assertTrue(headers.all { it == listOf(key) })
        val text = logged()
        assertFalse(text.contains(key), "API Key vazou para o log")
        assertFalse(text.contains("chave-sintetica"), "parte da API Key vazou para o log")
        assertTrue(AxisTransportLogGuard.isInstalled())
    }

    @Test
    fun `HTTP Basic nunca aparece no log com DEBUG ligado`() {
        callBoth("")

        assertCaptured()
        assertTrue(headers.all { it == listOf("Basic $basic") })
        val text = logged()
        assertFalse(text.contains(basic), "Basic vazou para o log")
        assertFalse(text.contains(password), "senha vazou para o log")
    }

    @Test
    fun `HTTPSender nao registra DEBUG mesmo com nivel DEBUG configurado`() {
        callBoth(key)

        assertTrue(appender.list.none { it.loggerName.startsWith("org.apache.axis.transport.http") && it.level.toInt() < Level.INFO_INT })
    }
}
