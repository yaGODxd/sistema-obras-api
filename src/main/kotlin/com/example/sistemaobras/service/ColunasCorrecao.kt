package com.example.sistemaobras.service

import java.time.LocalDateTime

/**
 * Lê as 7 colunas de correção de medidor (COLUNAS_CORRECAO, em DiarioBordoRepository) a partir
 * da posição [inicio] de uma linha: original inicial, original final, inicial corrigido,
 * final corrigido, quem corrigiu (nome ou login), quando, motivo. Linha sem essas colunas = sem correção.
 */
internal class ColunasCorrecao(r: Array<out Any?>, inicio: Int) {
    private val inicialOriginal = numero(r.getOrNull(inicio))
    private val finalOriginal = numero(r.getOrNull(inicio + 1))
    private val inicialCorrigido = numero(r.getOrNull(inicio + 2))
    private val finalCorrigido = numero(r.getOrNull(inicio + 3))

    val corrigido: Boolean = inicialCorrigido != null || finalCorrigido != null
    // Originais só quando aquele campo foi corrigido.
    val medidorInicialOriginal: Double? = if (inicialCorrigido != null) inicialOriginal else null
    val medidorFinalOriginal: Double? = if (finalCorrigido != null) finalOriginal else null
    val corrigidoPor: String? = r.getOrNull(inicio + 4)?.toString()
    val corrigidoEm: LocalDateTime? = dataHora(r.getOrNull(inicio + 5))
    val motivoCorrecao: String? = r.getOrNull(inicio + 6)?.toString()

    // Efetivos, para quem lê os ORIGINAIS na própria linha (AssinaturaService, por causa do hash).
    fun inicialEfetivo(original: Any?): Double = inicialCorrigido ?: original.toString().toDouble()
    fun finalEfetivo(original: Any?): Double? = finalCorrigido ?: numero(original)

    private companion object {
        fun numero(x: Any?): Double? = x?.toString()?.toDoubleOrNull()
        fun dataHora(x: Any?): LocalDateTime? = when (x) {
            null -> null
            is LocalDateTime -> x
            is java.sql.Timestamp -> x.toLocalDateTime()
            else -> LocalDateTime.parse(x.toString().replace(" ", "T"))
        }
    }
}
