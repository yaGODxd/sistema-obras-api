package com.example.sistemaobras.service

import com.example.sistemaobras.dto.CorrigirMedidoresRequest
import com.example.sistemaobras.dto.DiarioDetalheResponse
import com.example.sistemaobras.exception.NaoEncontradoException
import com.example.sistemaobras.exception.RegraNegocioException
import com.example.sistemaobras.repository.AssinaturaRepository
import com.example.sistemaobras.repository.DiarioBordoRepository
import com.example.sistemaobras.repository.TurnoRepository
import com.example.sistemaobras.repository.VeiculoRepository
import org.junit.jupiter.api.Test
import org.mockito.ArgumentCaptor
import org.mockito.BDDMockito.given
import org.mockito.Mockito
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder
import java.math.BigDecimal
import java.time.LocalDateTime
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

// Correção de medidor pelo gestor (PUT /diarios/{id}/medidores).
class CorrecaoMedidorTest {

    @Suppress("UNCHECKED_CAST")
    private fun <T> qualquer(): T {
        Mockito.any<T>()
        return null as T
    }

    private fun <T> igual(valor: T): T {
        Mockito.eq(valor)
        return valor
    }

    // BigDecimal comparado pelo valor (100 = 100.00).
    private fun valor(v: String): BigDecimal {
        Mockito.argThat<BigDecimal> { it != null && it.compareTo(BigDecimal(v)) == 0 }
        return BigDecimal(v)
    }

    private fun nulo(): BigDecimal? = Mockito.isNull()

    // ArgumentCaptor.capture() devolve null; o Kotlin barraria null num parâmetro não nulo.
    @Suppress("UNCHECKED_CAST")
    private fun <T> captura(c: ArgumentCaptor<T>): T {
        c.capture()
        return null as T
    }

    // As consultas de lista declaram Array<Any>, mas na prática vêm colunas null (como do banco).
    @Suppress("UNCHECKED_CAST")
    private fun semNulos(r: Array<Any?>): Array<Any> = r as Array<Any>

    private val repo = mock(DiarioBordoRepository::class.java)
    private val veiculoRepo = mock(VeiculoRepository::class.java)
    private val diarioService = mock(DiarioBordoService::class.java)
    private val logService = mock(LogService::class.java)
    private val service = CorrecaoMedidorService(repo, veiculoRepo, diarioService, logService)

    private val veiculoId = UUID.randomUUID()
    private val abertoN = LocalDateTime.of(2026, 10, 20, 12, 0)

    // Linha de COLUNAS_DIARIO_CORRECAO.
    private fun linha(
        id: UUID, status: String = "fechado", inicial: String = "12500.00", final: String? = "16000.00",
        inicialCorr: String? = null, finalCorr: String? = null, abertoEm: LocalDateTime = abertoN
    ): Array<Any?> = arrayOf(
        id.toString(), veiculoId.toString(), status, java.sql.Timestamp.valueOf(abertoEm), null,
        BigDecimal(inicial), final?.let { BigDecimal(it) }, inicialCorr?.let { BigDecimal(it) }, finalCorr?.let { BigDecimal(it) }
    )

    private fun preparar(n: Array<Any?>, medidorAtual: String = "16000.00") {
        given(repo.travarParaCorrecao(n[0].toString())).willReturn(listOf(n))
        given(veiculoRepo.travarParaCorrecao(veiculoId.toString())).willReturn(listOf(arrayOf<Any?>("Caminhão 1", BigDecimal(medidorAtual))))
        given(logService.loginAutenticado()).willReturn("gestor1")
        given(diarioService.buscarDetalhe(n[0].toString())).willReturn(
            DiarioDetalheResponse(UUID.fromString(n[0].toString()), "Caminhão 1", null, "ana", "Ana", 0.0, null, null,
                null, null, null, "fechado", null, null, null)
        )
    }

    private fun vizinho(lista: Array<Any?>) {
        given(repo.travarParaCorrecao(lista[0].toString())).willReturn(listOf(lista))
    }

    private fun pedido(inicial: Double? = null, final: Double? = null, propagar: Boolean = true) =
        CorrigirMedidoresRequest(inicial, final, "Digitou um zero a mais", propagar)

    // ===================== Recusas =====================

    @Test
    fun `id invalido inexistente aberto sem campos e final menor que inicial dao erro`() {
        assertFailsWith<RegraNegocioException> { service.corrigir("abc", pedido(final = 1.0)) }

        val id = UUID.randomUUID()
        assertFailsWith<NaoEncontradoException> { service.corrigir(id.toString(), pedido(final = 1.0)) }

        val aberto = linha(UUID.randomUUID(), status = "aberto", final = null)
        preparar(aberto)
        val e = assertFailsWith<RegraNegocioException> { service.corrigir(aberto[0].toString(), pedido(final = 13000.0)) }
        assertEquals("Só é possível corrigir o medidor de diário fechado ou assinado.", e.message)

        val n = linha(UUID.randomUUID())
        preparar(n)
        assertEquals("Informe o medidor inicial, o medidor final ou os dois.",
            assertFailsWith<RegraNegocioException> { service.corrigir(n[0].toString(), pedido()) }.message)
        assertEquals("O medidor final não pode ser menor que o medidor inicial.",
            assertFailsWith<RegraNegocioException> { service.corrigir(n[0].toString(), pedido(final = 12000.0)) }.message)
        // Inicial corrigido acima do final já gravado também é recusado.
        assertFailsWith<RegraNegocioException> { service.corrigir(n[0].toString(), pedido(inicial = 17000.0)) }
        assertEquals("Campo 'motivo' deve ter de 5 a 300 caracteres.", assertFailsWith<RegraNegocioException> {
            service.corrigir(n[0].toString(), CorrigirMedidoresRequest(null, 12600.0, "  ab  "))
        }.message)

        verify(repo, never()).gravarCorrecao(qualquer(), qualquer(), qualquer(), qualquer(), qualquer(), qualquer(), qualquer())
    }

    // ===================== Gravação =====================

    @Test
    fun `grava a correcao sem mexer no original e recalcula o percorrido`() {
        val id = UUID.randomUUID()
        val n = linha(id, status = "assinado")
        preparar(n)

        service.corrigir(id.toString(), pedido(final = 12600.0, propagar = false))

        verify(repo).gravarCorrecao(igual(id.toString()), nulo(), valor("12600"), valor("100"),
            igual("gestor1"), qualquer(), igual("Digitou um zero a mais"))
        verify(repo, never()).diarioSeguinte(qualquer(), qualquer(), qualquer())
        verify(repo, never()).diarioAnterior(qualquer(), qualquer(), qualquer())
    }

    @Test
    fun `segunda correcao mantem a correcao anterior do outro campo`() {
        val id = UUID.randomUUID()
        val n = linha(id, inicialCorr = "12400.00", final = "16000.00")
        preparar(n)

        service.corrigir(id.toString(), pedido(final = 12600.0, propagar = false))

        verify(repo).gravarCorrecao(igual(id.toString()), valor("12400"), valor("12600"), valor("200"),
            igual("gestor1"), qualquer(), qualquer())
    }

    // ===================== Vizinhos =====================

    @Test
    fun `final corrigido ajusta o diario seguinte encadeado`() {
        val id = UUID.randomUUID()
        val seguinteId = UUID.randomUUID()
        preparar(linha(id))
        val seguinte = linha(seguinteId, status = "assinado", inicial = "16000.00", final = "16080.00", abertoEm = abertoN.plusDays(1))
        given(repo.diarioSeguinte(veiculoId.toString(), id.toString(), abertoN)).willReturn(listOf(seguinte))
        vizinho(seguinte)

        val r = service.corrigir(id.toString(), pedido(final = 12600.0))

        verify(repo).gravarCorrecao(igual(seguinteId.toString()), valor("12600"), nulo(), valor("3480"),
            igual("gestor1"), qualquer(), igual("Ajuste encadeado a partir do diário $id. Motivo: Digitou um zero a mais"))
        assertEquals(1, r.diariosAjustados.size)
        assertEquals(seguinteId, r.diariosAjustados[0].id)
        assertEquals("medidorInicial", r.diariosAjustados[0].campo)
        assertEquals(16000.0, r.diariosAjustados[0].de)
        assertEquals(12600.0, r.diariosAjustados[0].para)
        assertTrue(r.avisos.isEmpty())
        // Um log por diário: o corrigido e o ajustado.
        verify(logService, times(2)).registrar(igual("gestor1"), Mockito.isNull(), igual("CORRIGIR_MEDIDOR"), qualquer(), Mockito.isNull())
    }

    @Test
    fun `seguinte nao encadeado aberto ou com percorrido negativo nao e ajustado`() {
        val id = UUID.randomUUID()
        preparar(linha(id))

        // Não encadeado (começou em outro valor).
        val outro = linha(UUID.randomUUID(), inicial = "16010.00", final = "16080.00")
        given(repo.diarioSeguinte(veiculoId.toString(), id.toString(), abertoN)).willReturn(listOf(outro))
        vizinho(outro)
        assertEquals(listOf("Diário seguinte não começa no medidor final antigo deste diário: não ajustado."),
            service.corrigir(id.toString(), pedido(final = 12600.0)).avisos)

        // Aberto (não é travado nem ajustado).
        val aberto = linha(UUID.randomUUID(), status = "aberto", inicial = "16000.00", final = null)
        given(repo.diarioSeguinte(veiculoId.toString(), id.toString(), abertoN)).willReturn(listOf(aberto))
        assertEquals(listOf("Diário seguinte ainda aberto: não ajustado."),
            service.corrigir(id.toString(), pedido(final = 12600.0)).avisos)
        verify(repo, never()).travarParaCorrecao(aberto[0].toString())

        // Encadeado, mas terminou antes do novo final: percorrido ficaria negativo.
        val curto = linha(UUID.randomUUID(), inicial = "16000.00", final = "12550.00")
        given(repo.diarioSeguinte(veiculoId.toString(), id.toString(), abertoN)).willReturn(listOf(curto))
        vizinho(curto)
        assertEquals(listOf("Diário seguinte ficaria com percorrido negativo: não ajustado."),
            service.corrigir(id.toString(), pedido(final = 12600.0)).avisos)

        for (v in listOf(outro, aberto, curto))
            verify(repo, never()).gravarCorrecao(igual(v[0].toString()), qualquer(), qualquer(), qualquer(), qualquer(), qualquer(), qualquer())
    }

    @Test
    fun `inicial corrigido ajusta o diario anterior encadeado`() {
        val id = UUID.randomUUID()
        val anteriorId = UUID.randomUUID()
        preparar(linha(id, inicial = "1250.00", final = "12600.00"))
        val anterior = linha(anteriorId, inicial = "12400.00", final = "1250.00", abertoEm = abertoN.minusDays(1))
        given(repo.diarioAnterior(veiculoId.toString(), id.toString(), abertoN)).willReturn(listOf(anterior))
        vizinho(anterior)

        val r = service.corrigir(id.toString(), pedido(inicial = 12500.0))

        verify(repo).gravarCorrecao(igual(id.toString()), valor("12500"), nulo(), valor("100"), qualquer(), qualquer(), qualquer())
        verify(repo).gravarCorrecao(igual(anteriorId.toString()), nulo(), valor("12500"), valor("100"),
            igual("gestor1"), qualquer(), igual("Ajuste encadeado a partir do diário $id. Motivo: Digitou um zero a mais"))
        assertEquals("medidorFinal", r.diariosAjustados.single().campo)
        assertEquals(1250.0, r.diariosAjustados.single().de)
        assertEquals(12500.0, r.diariosAjustados.single().para)
    }

    @Test
    fun `anterior aberto ou que ficaria com final menor que o inicial nao e ajustado`() {
        val id = UUID.randomUUID()
        preparar(linha(id, inicial = "1250.00", final = "12600.00"))

        val curto = linha(UUID.randomUUID(), inicial = "12550.00", final = "1250.00")
        given(repo.diarioAnterior(veiculoId.toString(), id.toString(), abertoN)).willReturn(listOf(curto))
        vizinho(curto)
        assertEquals(listOf("Diário anterior ficaria com o medidor final menor que o inicial: não ajustado."),
            service.corrigir(id.toString(), pedido(inicial = 12500.0)).avisos)

        val aberto = linha(UUID.randomUUID(), status = "aberto", inicial = "12400.00", final = null)
        given(repo.diarioAnterior(veiculoId.toString(), id.toString(), abertoN)).willReturn(listOf(aberto))
        assertEquals(listOf("Diário anterior ainda aberto: não ajustado."),
            service.corrigir(id.toString(), pedido(inicial = 12500.0)).avisos)

        verify(repo, never()).gravarCorrecao(igual(curto[0].toString()), qualquer(), qualquer(), qualquer(), qualquer(), qualquer(), qualquer())
    }

    @Test
    fun `sem vizinho nao ha aviso nem ajuste`() {
        val id = UUID.randomUUID()
        preparar(linha(id))
        val r = service.corrigir(id.toString(), pedido(final = 12600.0))
        assertTrue(r.avisos.isEmpty())
        assertTrue(r.diariosAjustados.isEmpty())
    }

    // ===================== Veículo =====================

    @Test
    fun `medidor atual do veiculo muda so quando e o fechamento mais recente`() {
        val id = UUID.randomUUID()
        preparar(linha(id))

        given(repo.fechamentoMaisRecente(veiculoId.toString())).willReturn(listOf(UUID.randomUUID().toString()))
        service.corrigir(id.toString(), pedido(final = 12600.0))
        verify(veiculoRepo, never()).atualizarMedidorAtual(qualquer(), qualquer(), qualquer())

        given(repo.fechamentoMaisRecente(veiculoId.toString())).willReturn(listOf(id.toString()))
        service.corrigir(id.toString(), pedido(final = 12600.0))
        verify(veiculoRepo).atualizarMedidorAtual(igual(veiculoId.toString()), valor("12600"), qualquer())

        val texto: ArgumentCaptor<String> = ArgumentCaptor.forClass(String::class.java)
        verify(logService, Mockito.atLeastOnce()).registrar(qualquer(), Mockito.isNull(), igual("CORRIGIR_MEDIDOR"), captura(texto), Mockito.isNull())
        assertTrue(texto.value.contains("Caminhão 1"))
        assertTrue(texto.value.contains("final 16000 → 12600"))
        assertTrue(texto.value.contains("medidor atual do veículo 16000 → 12600"))
        assertTrue(texto.value.endsWith("Motivo: Digitou um zero a mais"))
    }

    @Test
    fun `vizinho seguinte ajustado e o mais recente leva o medidor atual para o final dele`() {
        val id = UUID.randomUUID()
        val seguinteId = UUID.randomUUID()
        preparar(linha(id), medidorAtual = "16100.00")
        val seguinte = linha(seguinteId, inicial = "16000.00", final = "16080.00", abertoEm = abertoN.plusDays(1))
        given(repo.diarioSeguinte(veiculoId.toString(), id.toString(), abertoN)).willReturn(listOf(seguinte))
        vizinho(seguinte)
        given(repo.fechamentoMaisRecente(veiculoId.toString())).willReturn(listOf(seguinteId.toString()))

        service.corrigir(id.toString(), pedido(final = 12600.0))

        verify(veiculoRepo).atualizarMedidorAtual(igual(veiculoId.toString()), valor("16080"), qualquer())
    }

    // ===================== Exibição e assinatura =====================

    private fun usuarioPin() = arrayOf<Any?>("x", BCryptPasswordEncoder().encode("1234"), false, 0)

    // Linha de COLUNAS_DIARIO (AssinaturaRepository): 0-16 + correção 17-23.
    private fun linhaAssinatura(id: UUID, status: String, hash: String?, finalCorr: String? = null, percorrido: String = "3500.00") = arrayOf<Any?>(
        id.toString(), "Caminhão 1", "ABC1D23", "ana", "Ana", veiculoId.toString(),
        BigDecimal("12500.00"), BigDecimal("16000.00"), BigDecimal(percorrido),
        "Obra", null, null, status,
        java.sql.Timestamp.valueOf(abertoN), java.sql.Timestamp.valueOf(abertoN.plusHours(8)),
        if (status == "assinado") java.sql.Timestamp.valueOf(abertoN.plusHours(9)) else null, hash,
        BigDecimal("12500.00"), BigDecimal("16000.00"), null, finalCorr?.let { BigDecimal(it) },
        if (finalCorr != null) "Gestor Um" else null,
        if (finalCorr != null) java.sql.Timestamp.valueOf(abertoN.plusDays(2)) else null,
        if (finalCorr != null) "Digitou um zero a mais" else null
    )

    @Test
    fun `diario assinado e corrigido continua integro e mostra os efetivos`() {
        val assinaturaRepo = mock(AssinaturaRepository::class.java)
        val assinatura = AssinaturaService(assinaturaRepo, logService)
        val id = UUID.randomUUID()

        // Assina com os valores do motorista e guarda o hash.
        given(assinaturaRepo.buscarDiario(id.toString())).willReturn(listOf(linhaAssinatura(id, "fechado", null)))
        given(assinaturaRepo.dadosPin("ana")).willReturn(listOf(usuarioPin()))
        given(assinaturaRepo.assinarDiario(qualquer(), qualquer())).willReturn(1)
        assinatura.assinar("ana", id.toString(), "1234")
        val hash: ArgumentCaptor<String> = ArgumentCaptor.forClass(String::class.java)
        verify(assinaturaRepo).assinarDiario(igual(id.toString()), captura(hash))

        // Depois da correção do final (e do percorrido recalculado), o hash continua batendo.
        val corrigida = linhaAssinatura(id, "assinado", hash.value, finalCorr = "12600.00", percorrido = "100.00")
        given(assinaturaRepo.buscarDiario(id.toString())).willReturn(listOf(corrigida))
        val v = assinatura.verificar("gestor1", true, id.toString())
        assertTrue(v.integro)
        assertEquals("Conteúdo íntegro: nada foi alterado depois da assinatura.", v.mensagem)

        // Já o ORIGINAL mudado quebra a integridade (o hash usa mesmo os originais).
        val adulterada = corrigida.copyOf().also { it[7] = BigDecimal("12600.00") }
        given(assinaturaRepo.buscarDiario(id.toString())).willReturn(listOf(adulterada))
        assertFalse(assinatura.verificar("gestor1", true, id.toString()).integro)

        // A resposta da assinatura/histórico mostra o efetivo e o original.
        given(assinaturaRepo.historicoDoMotorista("ana", null, null, null)).willReturn(listOf(corrigida))
        val h = assinatura.historico("ana", null, null, null).single()
        assertEquals(12500.0, h.medidorInicial)
        assertEquals(12600.0, h.medidorFinal)
        assertEquals(100.0, h.medidorPercorrido)
        assertTrue(h.corrigido)
        assertNull(h.medidorInicialOriginal)
        assertEquals(16000.0, h.medidorFinalOriginal)
        assertEquals("Gestor Um", h.corrigidoPor)
        assertEquals(abertoN.plusDays(2), h.corrigidoEm)
        assertEquals("Digitou um zero a mais", h.motivoCorrecao)
    }

    @Test
    fun `listas e detalhe usam os efetivos da consulta e mostram os originais`() {
        val diarioService = DiarioBordoService(
            repo, mock(TurnoRepository::class.java), veiculoRepo, logService,
            mock(AssinaturaRepository::class.java), DiarioDoEvento(repo)
        )
        val id = UUID.randomUUID()
        val ts = java.sql.Timestamp.valueOf(abertoN)
        // 0-12 (medidores 4 e 5 já efetivos na consulta) + correção 13-19.
        val lista = arrayOf<Any?>(id.toString(), "Caminhão 1", null, "Ana", BigDecimal("12500.00"), BigDecimal("12600.00"),
            BigDecimal("100.00"), null, "assinado", ts, ts, veiculoId.toString(), "hodometro",
            BigDecimal("12500.00"), BigDecimal("16000.00"), null, BigDecimal("12600.00"), "Gestor Um", ts, "Digitou um zero a mais")
        given(repo.findDiariosPorFiltro(null, null, null)).willReturn(listOf(semNulos(lista)))
        val d = diarioService.listarDiarios(null, null, null).single()
        assertEquals(12600.0, d.medidorFinal)
        assertEquals(100.0, d.medidorPercorrido)
        assertTrue(d.corrigido)
        assertEquals(16000.0, d.medidorFinalOriginal)
        assertNull(d.medidorInicialOriginal)
        assertEquals("Gestor Um", d.corrigidoPor)

        // Detalhe: 0-17 + correção 18-24.
        val detalhe = arrayOf<Any?>(*lista.copyOfRange(0, 13), null, null, null, ts, "ana", *lista.copyOfRange(13, 20))
        given(repo.buscarDetalhe(id.toString())).willReturn(listOf(detalhe))
        val det = diarioService.buscarDetalhe(id.toString())
        assertEquals(12600.0, det.medidorFinal)
        assertEquals(16000.0, det.medidorFinalOriginal)
        assertEquals("Digitou um zero a mais", det.motivoCorrecao)
        assertEquals("ana", det.motoristaLogin)

        // Sem correção: corrigido=false e originais nulos.
        val semCorrecao = lista.copyOf().also { it[5] = BigDecimal("16000.00"); for (i in 15..19) it[i] = null }
        given(repo.findDiariosPorFiltro(null, null, null)).willReturn(listOf(semNulos(semCorrecao)))
        val s = diarioService.listarDiarios(null, null, null).single()
        assertFalse(s.corrigido)
        assertNull(s.medidorFinalOriginal)
        assertNull(s.corrigidoPor)
    }
}
