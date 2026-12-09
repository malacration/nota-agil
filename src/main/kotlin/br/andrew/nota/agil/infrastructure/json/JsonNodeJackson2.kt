package br.andrew.nota.agil.infrastructure.json

import tools.jackson.databind.JsonNode

/**
 * `asText()` do Jackson 2: null JSON vira "null", objeto/array/ausente vira "".
 *
 * No Jackson 3 o `asText()` virou `asString()`, que lanca excecao em objeto/array e devolve "" para
 * null JSON. A leitura dos XML do Qive (CT-e, NFS-e) foi escrita contando com o comportamento antigo.
 */
fun JsonNode.asTextJackson2(): String = when {
    isNull -> "null"
    isContainer || isMissingNode -> ""
    else -> asString("")
}
