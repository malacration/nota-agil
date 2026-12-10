package br.andrew.nota.agil.infrastructure

import br.andrew.wsdl.document.DocumentoBindingStub
import br.andrew.wsdl.document.DocumentoLocator
import br.andrew.wsdl.document.DocumentoPortType
import br.andrew.wsdl.workflow.WorkflowBindingStub
import br.andrew.wsdl.workflow.WorkflowLocator
import br.andrew.wsdl.workflow.WorkflowPortType
import org.apache.axis.AxisProperties
import org.apache.axis.client.Stub
import org.apache.axis.transport.http.HTTPConstants
import org.slf4j.LoggerFactory
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.web.util.UriComponentsBuilder
import java.net.URI
import java.net.URL
import java.util.Hashtable

@Configuration
class SoapConfig(val envrioment : SoftExpertEnvrioment) {

    private val log = LoggerFactory.getLogger(SoapConfig::class.java)

    init {
        // Antes de qualquer stub: o HTTPSender do Axis grava cabecalhos (Authorization) em DEBUG.
        AxisTransportLogGuard.install()
        val key = envrioment.apiKey()
        require(key == null || key.none { it == '\r' || it == '\n' }) {
            "soft.expert.authorization/softexpert.api.authorization contem quebra de linha"
        }
        if (key != null) {
            log.info("SoftExpert SOAP (Axis): autenticacao via API Key do API Gateway (cabecalho Authorization)")
        } else {
            log.warn("SoftExpert SOAP (Axis): API Key ausente, usando HTTP Basic (soft.expert.user)")
        }
    }

    @Bean
    fun workFlowBinding(): WorkflowPortType {
        return WorkflowBindingStub(
            getUrl(WorkflowLocator().workflowPortAddress),
            WorkflowLocator()
        ).also {
            configureAuth(it)
            configureAxisSsl(it)
        }
    }

    @Bean
    fun documentBinding(): DocumentoPortType {
        return DocumentoBindingStub(
            getUrl(DocumentoLocator().documentoPortAddress),
            DocumentoLocator()
        ).also {
            configureAuth(it)
            configureAxisSsl(it)
        }
    }

    fun getUrl(initialUri : String): URL {
        val configuredHost = envrioment.host.trim()
        if (configuredHost.isBlank()) return URL(initialUri)

        val initial = URI.create(initialUri)
        val result = if (configuredHost.startsWith("http://") || configuredHost.startsWith("https://")) {
            val override = URI.create(configuredHost)
            UriComponentsBuilder.newInstance()
                .scheme(override.scheme ?: initial.scheme)
                .host(override.host ?: override.authority)
                .apply {
                    if (override.port != -1) {
                        port(override.port)
                    } else if (initial.port != -1) {
                        port(initial.port)
                    }
                }
                .path(
                    if (override.path.isNullOrBlank() || override.path == "/") {
                        initial.path
                    } else {
                        override.path
                    },
                )
                .query(initial.query)
                .build(true)
                .toUriString()
        } else {
            UriComponentsBuilder.fromUriString(initialUri)
                .host(configuredHost)
                .build(true)
                .toUriString()
        }

        return URL(result)
    }

    /**
     * Com API Key: envia `Authorization: <key>` (sem `Bearer`) e nao define username/password,
     * para o Axis nao acrescentar um segundo `Authorization: Basic`. Sem API Key: HTTP Basic.
     */
    private fun configureAuth(stub: Stub) {
        val key = envrioment.apiKey()
        if (key != null) {
            stub._setProperty(
                HTTPConstants.REQUEST_HEADERS,
                Hashtable<String, String>().apply { put(HTTPConstants.HEADER_AUTHORIZATION, key) },
            )
        } else {
            stub.username = envrioment.user
            stub.password = envrioment.password
        }
    }

    private fun configureAxisSsl(stub: Stub) {
        val socketFactory = InsecureAxisSocketFactory::class.java.name
        AxisProperties.setProperty("axis.socketSecureFactory", socketFactory)
        stub._setProperty(
            "axis.socketSecureFactory",
            socketFactory,
        )
    }
}
