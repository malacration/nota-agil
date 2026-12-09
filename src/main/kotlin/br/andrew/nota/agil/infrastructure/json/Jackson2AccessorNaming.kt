package br.andrew.nota.agil.infrastructure.json

import tools.jackson.databind.cfg.MapperConfig
import tools.jackson.databind.introspect.AccessorNamingStrategy
import tools.jackson.databind.introspect.AnnotatedClass
import tools.jackson.databind.introspect.DefaultAccessorNamingStrategy

/**
 * Nomes de propriedade a partir de getters/setters como o Jackson 2 fazia ("legacy mangling").
 *
 * O Jackson 2 baixava TODAS as maiusculas iniciais do nome do getter: `getXNome` virava "xnome",
 * `getNCT` virava "nct". O Jackson 3 so tem a regra do Java Beans (`getXNome` vira "XNome"), o que
 * mudaria nomes no JSON das respostas (ex.: modelos do Qive e tipos gerados pelo Axis) e quebraria o
 * vinculo getter/parametro do construtor em alguns modelos.
 *
 * Tambem como no Jackson 2, nao ha validacao da primeira letra apos o prefixo (o Jackson 3 recusa
 * por padrao "get_x" e "getx"). Copia da solucao do sap-rovema (mesma migracao).
 */
class Jackson2AccessorNaming : DefaultAccessorNamingStrategy.Provider("set", "with", "get", "is", null) {

    override fun forPOJO(config: MapperConfig<*>, targetClass: AnnotatedClass): AccessorNamingStrategy =
        Strategy(config, targetClass, _setterPrefix, _getterPrefix, _isGetterPrefix)

    class Strategy(
        config: MapperConfig<*>,
        forClass: AnnotatedClass,
        mutatorPrefix: String?,
        getterPrefix: String?,
        isGetterPrefix: String?,
    ) : DefaultAccessorNamingStrategy(config, forClass, mutatorPrefix, getterPrefix, isGetterPrefix, null) {

        /** Copia do `legacyManglePropertyName` do Jackson 2.x (DefaultAccessorNamingStrategy). */
        override fun stdManglePropertyName(basename: String, offset: Int): String? {
            val end = basename.length
            if (end == offset) return null
            val first = basename[offset]
            if (first == first.lowercaseChar()) return basename.substring(offset)
            val sb = StringBuilder(end - offset)
            var i = offset
            while (i < end) {
                val c = basename[i]
                val d = c.lowercaseChar()
                if (c == d) {
                    sb.append(basename, i, end)
                    break
                }
                sb.append(d)
                i++
            }
            return sb.toString()
        }
    }
}
