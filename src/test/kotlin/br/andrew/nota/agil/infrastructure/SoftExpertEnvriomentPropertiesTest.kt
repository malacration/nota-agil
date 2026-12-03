package br.andrew.nota.agil.infrastructure

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.springframework.boot.test.context.runner.ApplicationContextRunner

/** Resolucao das propriedades de autenticacao SOAP, sem iniciar a aplicacao. */
class SoftExpertEnvriomentPropertiesTest {

    private val runner = ApplicationContextRunner().withUserConfiguration(SoftExpertEnvrioment::class.java)

    @Test
    fun `reutiliza softexpert api authorization`() {
        runner.withPropertyValues("softexpert.api.authorization=chave-rest").run {
            assertEquals("chave-rest", it.getBean(SoftExpertEnvrioment::class.java).apiKey())
        }
    }

    @Test
    fun `soft expert authorization sobrescreve a chave do REST`() {
        runner.withPropertyValues("softexpert.api.authorization=chave-rest", "soft.expert.authorization=chave-soap").run {
            assertEquals("chave-soap", it.getBean(SoftExpertEnvrioment::class.java).apiKey())
        }
    }

    @Test
    fun `soft expert authorization vazio forca HTTP Basic`() {
        runner.withPropertyValues("softexpert.api.authorization=chave-rest", "soft.expert.authorization=").run {
            assertNull(it.getBean(SoftExpertEnvrioment::class.java).apiKey())
        }
    }

    @Test
    fun `sem nenhuma propriedade inicia em HTTP Basic sem credenciais fixas`() {
        runner.run {
            val env = it.getBean(SoftExpertEnvrioment::class.java)
            assertNull(env.apiKey())
            assertEquals("", env.user)
            assertEquals("", env.password)
        }
    }
}
