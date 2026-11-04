package com.example.sistemaobras.service

import com.example.sistemaobras.dto.CorrecaoMedidoresResponse
import com.example.sistemaobras.dto.CorrigirMedidoresRequest
import com.example.sistemaobras.dto.DiarioAjustadoResponse
import com.example.sistemaobras.exception.NaoEncontradoException
import com.example.sistemaobras.exception.RegraNegocioException
import com.example.sistemaobras.exception.uuidValido
import com.example.sistemaobras.repository.DiarioBordoRepository
import com.example.sistemaobras.repository.VeiculoRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.math.BigDecimal
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.UUID

/**
 * Correção do medidor (hodômetro/horímetro) de um diário fechado ou assinado, pelo gestor.
 *
 * - Os valores ORIGINAIS (o que o motorista digitou e assinou) nunca mudam: a correção vai para
 *   medidor_inicial_corrigido / medidor_final_corrigido. Valor efetivo = COALESCE(corrigido, original).
 * - O hash da assinatura usa os originais, então GET /diarios/{id}/verificar continua "íntegro".
 * - medidor_percorrido (não entra no hash) é recalculado com os efetivos.
 * - propagar = true ajusta o vizinho imediato do mesmo veículo quando ele estava encadeado
 *   (o app sugere como inicial o medidor atual do veículo, então o erro costuma se repetir).
 */
@Service
class CorrecaoMedidorService(
    private val diarioRepository: DiarioBordoRepository,
    private val veiculoRepository: VeiculoRepository,
    private val diarioBordoService: DiarioBordoService,
    private val logService: LogService
) {

    // Diário como a correção enxerga: originais e correções separados.
    internal data class Linha(
        val id: UUID,
        val veiculoId: UUID,
        val status: String,
        val abertoEm: LocalDateTime,
        val inicialOriginal: BigDecimal,
        val finalOriginal: BigDecimal?,
        val inicialCorrigido: BigDecimal?,
        val finalCorrigido: BigDecimal?
    ) {
        val inicialEfetivo: BigDecimal get() = inicialCorrigido ?: inicialOriginal
        val finalEfetivo: BigDecimal? get() = finalCorrigido ?: finalOriginal
        val ajustavel: Boolean get() = status == "fechado" || status == "assinado"
    }

    @Transactional
    fun corrigir(id: String, request: CorrigirMedidoresRequest): CorrecaoMedidoresResponse {
        val diarioId = uuidValido(id).toString()
        val novoInicial = request.medidorInicial?.let { BigDecimal.valueOf(it) }
        val novoFinal = request.medidorFinal?.let { BigDecimal.valueOf(it) }
        if (novoInicial == null && novoFinal == null)
            throw RegraNegocioException("Informe o medidor inicial, o medidor final ou os dois.")
        val motivo = request.motivo?.trim().orEmpty()
        if (motivo.length !in 5..300)
            throw RegraNegocioException("Campo 'motivo' deve ter de 5 a 300 caracteres.")

        // Trava: primeiro o diário, depois o veículo (até o fim da transação).
        val diario = diarioRepository.travarParaCorrecao(diarioId).firstOrNull()?.let(::linha)
            ?: throw NaoEncontradoException("Diário não encontrado.")
        if (!diario.ajustavel)
            throw RegraNegocioException("Só é possível corrigir o medidor de diário fechado ou assinado.")
        val veiculo = veiculoRepository.travarParaCorrecao(diario.veiculoId.toString()).firstOrNull()
        val veiculoDescricao = veiculo?.get(0)?.toString() ?: diario.veiculoId.toString()
        val medidorAtual = veiculo?.get(1)?.let { BigDecimal(it.toString()) }

        val inicialDepois = novoInicial ?: diario.inicialEfetivo
        val finalDepois = novoFinal ?: diario.finalEfetivo
        if (finalDepois != null && finalDepois < inicialDepois)
            throw RegraNegocioException("O medidor final não pode ser menor que o medidor inicial.")

        val autor = logService.loginAutenticado() ?: "sistema"
        val agora = LocalDateTime.now(ZoneOffset.UTC)

        gravar(diario, novoInicial ?: diario.inicialCorrigido, novoFinal ?: diario.finalCorrigido, autor, agora, motivo)
        // Um registro de log por diário (gravados no fim, para incluir a mudança do medidor atual do veículo).
        // Cada texto em duas partes (antes e depois do "Motivo"), para encaixar o medidor atual do veículo.
        val logs = linkedMapOf<UUID, Pair<String, String>>(
            diario.id to Pair(
                "Medidor corrigido — Diário ${diario.id}, Veículo: $veiculoDescricao" +
                    mudanca("inicial", diario.inicialEfetivo, novoInicial) +
                    mudanca("final", diario.finalEfetivo, novoFinal),
                ". Motivo: $motivo"
            )
        )

        val ajustados = mutableListOf<DiarioAjustadoResponse>()
        val avisos = mutableListOf<String>()
        // Diários mexidos e o final efetivo de cada um depois da correção (para o medidor_atual do veículo).
        val tocados = mutableListOf(diario.id to finalDepois)

        if (request.propagar) {
            val motivoEncadeado = "Ajuste encadeado a partir do diário ${diario.id}. Motivo: $motivo"

            // Final de N mudou: o diário SEGUINTE pode ter começado no final errado.
            if (novoFinal != null && diario.finalEfetivo?.compareTo(novoFinal) != 0) {
                val antigo = diario.finalEfetivo
                val seguinte = diarioRepository.diarioSeguinte(diario.veiculoId.toString(), diario.id.toString(), diario.abertoEm)
                    .firstOrNull()?.let(::linha)?.let(::travar)
                when {
                    seguinte == null -> {}
                    !seguinte.ajustavel -> avisos += "Diário seguinte ainda aberto: não ajustado."
                    antigo == null || seguinte.inicialEfetivo.compareTo(antigo) != 0 ->
                        avisos += "Diário seguinte não começa no medidor final antigo deste diário: não ajustado."
                    seguinte.finalEfetivo != null && seguinte.finalEfetivo!! < novoFinal ->
                        avisos += "Diário seguinte ficaria com percorrido negativo: não ajustado."
                    else -> {
                        gravar(seguinte, novoFinal, seguinte.finalCorrigido, autor, agora, motivoEncadeado)
                        ajustados += DiarioAjustadoResponse(seguinte.id, "medidorInicial", seguinte.inicialEfetivo.toDouble(), novoFinal.toDouble())
                        tocados += seguinte.id to seguinte.finalEfetivo
                        logs[seguinte.id] = Pair(
                            "Ajuste encadeado — Diário ${seguinte.id}, Veículo: $veiculoDescricao" +
                                mudanca("inicial", seguinte.inicialEfetivo, novoFinal),
                            " (a partir do diário ${diario.id}). Motivo: $motivo"
                        )
                    }
                }
            }

            // Inicial de N mudou: o diário ANTERIOR pode ter terminado no inicial errado.
            if (novoInicial != null && diario.inicialEfetivo.compareTo(novoInicial) != 0) {
                val antigo = diario.inicialEfetivo
                val anterior = diarioRepository.diarioAnterior(diario.veiculoId.toString(), diario.id.toString(), diario.abertoEm)
                    .firstOrNull()?.let(::linha)?.let(::travar)
                when {
                    anterior == null -> {}
                    !anterior.ajustavel -> avisos += "Diário anterior ainda aberto: não ajustado."
                    anterior.finalEfetivo == null || anterior.finalEfetivo!!.compareTo(antigo) != 0 ->
                        avisos += "Diário anterior não termina no medidor inicial antigo deste diário: não ajustado."
                    novoInicial < anterior.inicialEfetivo ->
                        avisos += "Diário anterior ficaria com o medidor final menor que o inicial: não ajustado."
                    else -> {
                        gravar(anterior, anterior.inicialCorrigido, novoInicial, autor, agora, motivoEncadeado)
                        ajustados += DiarioAjustadoResponse(anterior.id, "medidorFinal", anterior.finalEfetivo?.toDouble(), novoInicial.toDouble())
                        tocados += anterior.id to novoInicial
                        logs[anterior.id] = Pair(
                            "Ajuste encadeado — Diário ${anterior.id}, Veículo: $veiculoDescricao" +
                                mudanca("final", anterior.finalEfetivo, novoInicial),
                            " (a partir do diário ${diario.id}). Motivo: $motivo"
                        )
                    }
                }
            }
        }

        // Veículo: só se um dos diários mexidos for o fechamento mais recente dele (por fechado_em).
        val maisRecente = diarioRepository.fechamentoMaisRecente(diario.veiculoId.toString()).firstOrNull()
        val recente = tocados.firstOrNull { it.first.toString() == maisRecente }
        val novoMedidorAtual = recente?.second
        if (recente != null && novoMedidorAtual != null &&
            (medidorAtual == null || medidorAtual.compareTo(novoMedidorAtual) != 0)) {
            veiculoRepository.atualizarMedidorAtual(diario.veiculoId.toString(), novoMedidorAtual, agora)
            logs[recente.first]?.let { (inicio, fim) ->
                logs[recente.first] = Pair(inicio + "; medidor atual do veículo ${texto(medidorAtual)} → ${texto(novoMedidorAtual)}", fim)
            }
        }
        logs.values.forEach { (inicio, fim) -> logService.registrar(autor, null, "CORRIGIR_MEDIDOR", inicio + fim) }

        return CorrecaoMedidoresResponse(
            diario = diarioBordoService.buscarDetalhe(diarioId),
            diariosAjustados = ajustados,
            avisos = avisos
        )
    }

    // Vizinho só é travado se puder ser ajustado (aberto fica sem trava: ver DiarioBordoRepository.diarioSeguinte).
    private fun travar(vizinho: Linha): Linha =
        if (!vizinho.ajustavel) vizinho
        else diarioRepository.travarParaCorrecao(vizinho.id.toString()).firstOrNull()?.let(::linha) ?: vizinho

    private fun gravar(d: Linha, inicialCorrigido: BigDecimal?, finalCorrigido: BigDecimal?, autor: String, agora: LocalDateTime, motivo: String) {
        val inicial = inicialCorrigido ?: d.inicialOriginal
        val percorrido = (finalCorrigido ?: d.finalOriginal)?.subtract(inicial)
        diarioRepository.gravarCorrecao(d.id.toString(), inicialCorrigido, finalCorrigido, percorrido, autor, agora, motivo)
    }

    private fun mudanca(campo: String, de: BigDecimal?, para: BigDecimal?): String =
        if (para == null) "" else "; $campo ${texto(de)} → ${texto(para)}"

    private fun texto(x: BigDecimal?): String = x?.stripTrailingZeros()?.toPlainString() ?: "—"

    private fun linha(r: Array<Any?>) = Linha(
        id = UUID.fromString(r[0].toString()),
        veiculoId = UUID.fromString(r[1].toString()),
        status = r[2].toString(),
        abertoEm = dataHora(r[3]),
        inicialOriginal = BigDecimal(r[5].toString()),
        finalOriginal = r[6]?.let { BigDecimal(it.toString()) },
        inicialCorrigido = r[7]?.let { BigDecimal(it.toString()) },
        finalCorrigido = r[8]?.let { BigDecimal(it.toString()) }
    )

    private fun dataHora(x: Any?): LocalDateTime = when (x) {
        is LocalDateTime -> x
        is java.sql.Timestamp -> x.toLocalDateTime()
        else -> LocalDateTime.parse(x.toString().replace(" ", "T"))
    }
}
