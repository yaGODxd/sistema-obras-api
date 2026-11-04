package com.example.sistemaobras.dto

import com.fasterxml.jackson.annotation.JsonUnwrapped
import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.PositiveOrZero
import jakarta.validation.constraints.Size

// PUT /diarios/{id}/medidores (gestor). Pelo menos um dos dois medidores (conferido no service).
data class CorrigirMedidoresRequest(
    @field:Schema(description = "Medidor inicial correto (opcional se vier o final).", example = "12500.0")
    @field:PositiveOrZero(message = MensagensValidacao.NAO_NEGATIVO)
    val medidorInicial: Double? = null,
    @field:Schema(description = "Medidor final correto (opcional se vier o inicial).", example = "12620.0")
    @field:PositiveOrZero(message = MensagensValidacao.NAO_NEGATIVO)
    val medidorFinal: Double? = null,
    @field:Schema(description = "Por que o valor foi corrigido (5 a 300 caracteres).", example = "Motorista digitou um zero a mais no hodômetro.")
    @field:NotBlank(message = MensagensValidacao.OBRIGATORIO)
    @field:Size(min = 5, max = 300, message = MensagensValidacao.TAMANHO_ENTRE)
    val motivo: String? = null,
    @field:Schema(description = "Ajustar também o diário vizinho encadeado (padrão true).", example = "true")
    val propagar: Boolean = true
)

data class DiarioAjustadoResponse(
    val id: java.util.UUID,
    @field:Schema(description = "medidorInicial ou medidorFinal")
    val campo: String,
    val de: Double?,
    val para: Double
)

// Resposta: os campos do detalhe do diário (no mesmo nível) + diariosAjustados + avisos.
data class CorrecaoMedidoresResponse(
    @field:JsonUnwrapped
    val diario: DiarioDetalheResponse,
    val diariosAjustados: List<DiarioAjustadoResponse> = emptyList(),
    @field:Schema(description = "Vizinhos que NÃO foram ajustados e o motivo.")
    val avisos: List<String> = emptyList()
)
