package com.example.sistemaobras.dto

import java.time.LocalDateTime
import java.util.UUID

data class DiarioResponse(
    val id: UUID?,
    val veiculoDescricao: String,
    val veiculoPlaca: String?,
    val motoristaNome: String,
    val medidorInicial: Double,
    val medidorFinal: Double?,
    val medidorPercorrido: Double?,
    val destino: String?,
    val status: String,
    val abertoEm: LocalDateTime?,
    val fechadoEm: LocalDateTime?,
    val veiculoId: UUID? = null,
    // Tipo de medidor do veículo (vem de tipo_veiculo.medidor).
    val tipoMedidor: String? = null,
    // Correção de medidor pelo gestor. medidorInicial/medidorFinal/medidorPercorrido acima já são
    // os EFETIVOS (corrigido, se houver; senão o digitado). Os originais só vêm quando aquele campo foi corrigido.
    val corrigido: Boolean = false,
    val medidorInicialOriginal: Double? = null,
    val medidorFinalOriginal: Double? = null,
    val corrigidoPor: String? = null,
    val corrigidoEm: LocalDateTime? = null,
    val motivoCorrecao: String? = null
)