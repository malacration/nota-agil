package br.andrew.nota.agil.infrastructure

import org.apache.commons.logging.Log
import java.lang.reflect.Modifier

/**
 * Impede que o transporte HTTP do Axis 1.4 grave credenciais em log.
 *
 * `HTTPSender.writeToSocket` monta a requisicao HTTP completa (incluindo `Authorization`, seja a
 * API Key do API Gateway ou o HTTP Basic) e a envia para `log.debug(...)`. Basta alguem ligar DEBUG
 * no root ou em `org.apache.axis` durante uma investigacao para a credencial ir para o log.
 *
 * Configuracao de nivel de log nao basta: os arquivos de propriedades nao estao no repositorio e
 * podem ser alterados em tempo de execucao (por exemplo pelo actuator `/loggers`). Por isso o campo
 * estatico `log` das classes de envio e trocado por um [Log] que delega INFO/WARN/ERROR/FATAL e
 * descarta sempre DEBUG/TRACE, independentemente do nivel configurado.
 */
object AxisTransportLogGuard {

    /** Classes do Axis que registram cabecalhos HTTP de saida em DEBUG. */
    val SENDERS = listOf(
        "org.apache.axis.transport.http.HTTPSender",
        "org.apache.axis.transport.http.CommonsHTTPSender",
    )

    @Synchronized
    fun install() {
        SENDERS.forEach { className ->
            try {
                val field = Class.forName(className).getDeclaredField("log")
                check(Modifier.isStatic(field.modifiers) && !Modifier.isFinal(field.modifiers)) {
                    "campo log inesperado em $className"
                }
                field.isAccessible = true
                val current = field.get(null) as Log
                if (current !is NoDebugLog) field.set(null, NoDebugLog(current))
            } catch (e: ClassNotFoundException) {
                // classe ausente: nada a proteger
            } catch (e: LinkageError) {
                // CommonsHTTPSender sem commons-httpclient no classpath: nao e utilizavel
            }
        }
    }

    /** Verdadeiro se o envio HTTP padrao do Axis esta protegido. */
    fun isInstalled(): Boolean =
        Class.forName(SENDERS.first()).getDeclaredField("log")
            .apply { isAccessible = true }.get(null) is NoDebugLog

    internal class NoDebugLog(private val delegate: Log) : Log {
        override fun isDebugEnabled() = false
        override fun isTraceEnabled() = false
        override fun debug(message: Any?) {}
        override fun debug(message: Any?, t: Throwable?) {}
        override fun trace(message: Any?) {}
        override fun trace(message: Any?, t: Throwable?) {}
        override fun isInfoEnabled() = delegate.isInfoEnabled
        override fun isWarnEnabled() = delegate.isWarnEnabled
        override fun isErrorEnabled() = delegate.isErrorEnabled
        override fun isFatalEnabled() = delegate.isFatalEnabled
        override fun info(message: Any?) = delegate.info(message)
        override fun info(message: Any?, t: Throwable?) = delegate.info(message, t)
        override fun warn(message: Any?) = delegate.warn(message)
        override fun warn(message: Any?, t: Throwable?) = delegate.warn(message, t)
        override fun error(message: Any?) = delegate.error(message)
        override fun error(message: Any?, t: Throwable?) = delegate.error(message, t)
        override fun fatal(message: Any?) = delegate.fatal(message)
        override fun fatal(message: Any?, t: Throwable?) = delegate.fatal(message, t)
    }
}
