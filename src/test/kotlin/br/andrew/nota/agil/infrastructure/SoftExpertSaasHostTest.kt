package br.andrew.nota.agil.infrastructure

import br.andrew.nota.agil.softexpert.SoftExpertConsultaParserTest
import br.andrew.nota.agil.softexpert.infrastructure.SoftExpertConfiguration
import br.andrew.nota.agil.softexpert.infrastructure.SoftExpertConsultaParser
import br.andrew.nota.agil.softexpert.infrastructure.SoftexpertWebClientConfig
import br.andrew.nota.agil.softexpert.service.SoftExpertConsultaService
import br.andrew.wsdl.document.DocumentoLocator
import br.andrew.wsdl.workflow.WorkflowLocator
import org.apache.axis.client.Stub
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.springframework.boot.test.context.runner.ApplicationContextRunner
import org.springframework.http.HttpMethod
import org.springframework.http.MediaType
import org.springframework.test.web.client.MockRestServiceServer
import org.springframework.test.web.client.match.MockRestRequestMatchers.header
import org.springframework.test.web.client.match.MockRestRequestMatchers.method
import org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo
import org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess
import javax.xml.rpc.Stub as RpcStub

/**
 * Host SaaS do SoftExpert (`https://rovema.softexpert.app`): as regras de troca de host devem
 * manter o caminho `/apigateway/se/ws/...` do WSDL nos stubs Axis, e os clientes RestClient
 * devem chamar os mesmos caminhos `/apigateway/...` nesse host. Sem chamada externa.
 */
class SoftExpertSaasHostTest {

    private val saas = "https://rovema.softexpert.app"

    private fun endpoint(stub: Any) = (stub as Stub)._getProperty(RpcStub.ENDPOINT_ADDRESS_PROPERTY)

    @Test
    fun `stubs Axis usam o host SaaS e preservam o caminho do API Gateway`() {
        listOf(saas, "$saas/", "rovema.softexpert.app").forEach { host ->
            val config = SoapConfig(SoftExpertEnvrioment(host, "", "", "chave-de-teste"))

            assertEquals("$saas/apigateway/se/ws/wf_ws.php", endpoint(config.workFlowBinding()), host)
            assertEquals("$saas/apigateway/se/ws/dc_ws.php", endpoint(config.documentBinding()), host)
            assertEquals("$saas/apigateway/se/ws/wf_ws.php",
                config.getUrl(WorkflowLocator().workflowPortAddress).toString(), host)
            assertEquals("$saas/apigateway/se/ws/dc_ws.php",
                config.getUrl(DocumentoLocator().documentoPortAddress).toString(), host)
        }
    }

    @Test
    fun `soft expert host vazio herda softexpert api url SaaS`() {
        // `soft.expert.host` ausente resolve para `softexpert.api.url` (ver SoftExpertEnvrioment).
        ApplicationContextRunner()
            .withUserConfiguration(SoftExpertEnvrioment::class.java)
            .withPropertyValues("softexpert.api.url=$saas", "softexpert.api.authorization=chave-de-teste")
            .run {
                val config = SoapConfig(it.getBean(SoftExpertEnvrioment::class.java))
                assertEquals("$saas/apigateway/se/ws/wf_ws.php", endpoint(config.workFlowBinding()))
                assertEquals("$saas/apigateway/se/ws/dc_ws.php", endpoint(config.documentBinding()))
            }
    }

    @Test
    fun `consultas RestClient chamam os caminhos do API Gateway no host SaaS`() {
        val webConfig = SoftexpertWebClientConfig()
        // Usa o RestClient real da aplicacao (baseUrl + Authorization), trocando so a camada HTTP.
        val builder = webConfig.softexpertRest(SoftExpertConfiguration(saas, "chave-de-teste")).mutate()
        val server = MockRestServiceServer.bindTo(builder).build()
        val rest = builder.build()
        val consulta = SoftExpertConsultaService(webConfig.softexpertConsultaSoap(rest), SoftExpertConsultaParser())

        server.expect(requestTo("$saas/apigateway/se/ws/adm_ws.php"))
            .andExpect(method(HttpMethod.POST))
            .andExpect(header("Authorization", "chave-de-teste"))
            .andRespond(withSuccess(SoftExpertConsultaParserTest.USER_SOAP, MediaType.parseMediaType("text/xml; charset=UTF-8")))
        server.expect(requestTo("$saas/apigateway/se/ws/wf_ws.php"))
            .andExpect(method(HttpMethod.POST))
            .andExpect(header("Authorization", "chave-de-teste"))
            .andRespond(withSuccess(SoftExpertConsultaParserTest.soap("urn:workflow", "getWorkflowResponse",
                "<Status>SUCCESS</Status><WorkflowTitle>Nota</WorkflowTitle><StarterUser>001</StarterUser>"), MediaType.TEXT_XML))
        server.expect(requestTo("$saas/apigateway/se/exp/chatbot/api/instance.php?cdUser=2&cdProduct=39&fgLanguage=2&fgStatus=1&qtLimit=2"))
            .andExpect(method(HttpMethod.GET))
            .andExpect(header("Authorization", "chave-de-teste"))
            .andRespond(withSuccess("""{"success":true,"response":{"total":1,"results":[{"oid":"1","identifier":"WF001","fgStatus":1}]}}""", MediaType.APPLICATION_JSON))

        assertEquals("001", consulta.usuario("001").matricula)
        assertEquals("Nota", consulta.instancia("WF001").title)
        assertEquals("WF001", webConfig.softexpertApi(rest).workflow
            .search("2", fgLanguage = 2, fgStatus = 1, qtLimit = 2).getOrThrow().results.single().identifier)
        server.verify()
    }
}
