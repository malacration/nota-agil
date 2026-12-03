package br.andrew.nota.agil.infrastructure

import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Configuration
import org.springframework.stereotype.Component

/**
 * Configuracao dos stubs SOAP (Axis) do SoftExpert.
 *
 * Autenticacao: se [authorization] estiver preenchido, os stubs enviam `Authorization: <valor>`
 * (API Key do API Gateway, sem `Bearer`) e NAO usam HTTP Basic. Por padrao reutiliza
 * `softexpert.api.authorization` (a mesma API Key ja usada pelo REST e pelas consultas SOAP);
 * `soft.expert.authorization` permite sobrescrever. Vazio -> HTTP Basic com [user]/[password].
 */
@Component
@Configuration
class SoftExpertEnvrioment(
    @Value("\${soft.expert.host:\${softexpert.api.url:}}") val host : String,
    @Value("\${soft.expert.user:}") val user : String,
    @Value("\${soft.expert.password:}") val password : String,
    @Value("\${soft.expert.authorization:\${softexpert.api.authorization:}}") val authorization : String,
) {

    /** API Key do API Gateway, sem espacos nas pontas, ou `null` quando o modo e HTTP Basic. */
    fun apiKey(): String? = authorization.trim().takeIf { it.isNotEmpty() }

}
