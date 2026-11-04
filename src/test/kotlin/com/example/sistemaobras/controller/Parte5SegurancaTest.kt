package com.example.sistemaobras.controller

import com.example.sistemaobras.dto.AbastecimentoRequest
import com.example.sistemaobras.repository.*
import com.example.sistemaobras.security.JwtService
import com.example.sistemaobras.security.SecurityConfig
import com.example.sistemaobras.service.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.BDDMockito.given
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest
import org.springframework.context.annotation.Import
import org.springframework.http.MediaType
import org.springframework.test.context.TestPropertySource
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.header
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import kotlin.test.assertEquals

// Parte 5 com o interruptor LIGADO (APP_SEGURANCA_EXIGIR_JWT=true) e CORS restrito.
@WebMvcTest
@Import(SecurityConfig::class)
@TestPropertySource(properties = ["app.seguranca.exigir-jwt=true", "app.cors.origens=http://localhost:4200"])
class Parte5SegurancaTest {

    @Autowired lateinit var mockMvc: MockMvc

    @MockitoBean lateinit var jwtService: JwtService
    @MockitoBean lateinit var usuarioService: UsuarioService
    @MockitoBean lateinit var veiculoService: VeiculoService
    @MockitoBean lateinit var manutencaoService: ManutencaoService
    @MockitoBean lateinit var abastecimentoService: AbastecimentoService
    @MockitoBean lateinit var ocorrenciaService: OcorrenciaService
    @MockitoBean lateinit var rastreamentoService: RastreamentoService
    @MockitoBean lateinit var turnoService: TurnoService
    @MockitoBean lateinit var diarioBordoService: DiarioBordoService
    @MockitoBean lateinit var correcaoMedidorService: CorrecaoMedidorService
    @MockitoBean lateinit var assinaturaService: AssinaturaService
    @MockitoBean lateinit var logService: LogService
    @MockitoBean lateinit var diarioDoEvento: DiarioDoEvento
    @MockitoBean lateinit var usuarioRepository: UsuarioRepository
    @MockitoBean lateinit var mecanicoRepository: MecanicoRepository
    @MockitoBean lateinit var postoRepository: PostoRepository
    @MockitoBean lateinit var secretariaRepository: SecretariaRepository
    @MockitoBean lateinit var motivoUsoRepository: MotivoUsoRepository
    @MockitoBean lateinit var fotoService: FotoService
    @MockitoBean lateinit var checklistTemplateRepository: ChecklistTemplateRepository
    @MockitoBean lateinit var checklistItemRepository: ChecklistItemRepository
    @MockitoBean lateinit var checklistRespostaRepository: ChecklistRespostaRepository

    @BeforeEach
    fun tokens() {
        mapOf("tg" to ("gestor1" to "gestor"), "tm" to ("ana" to "motorista")).forEach { (token, quem) ->
            given(jwtService.validarToken(token)).willReturn(true)
            given(jwtService.extrairLogin(token)).willReturn(quem.first)
            given(jwtService.extrairPerfil(token)).willReturn(quem.second)
        }
    }

    // Mockito.any() devolve null; o cast evita a checagem de nulo do Kotlin.
    @Suppress("UNCHECKED_CAST")
    private fun <T> qualquer(): T {
        org.mockito.Mockito.any<T>()
        return null as T
    }

    private fun MockHttpServletRequestBuilder.token(t: String) = header("Authorization", "Bearer $t")
    private fun MockHttpServletRequestBuilder.json(corpo: String) = contentType(MediaType.APPLICATION_JSON).content(corpo)

    @Test
    fun `sem token so o login e publico`() {
        mockMvc.perform(get("/veiculos"))
            .andExpect(status().isUnauthorized)
            .andExpect(jsonPath("$.erro").value("Não autenticado. Faça login novamente."))
        mockMvc.perform(post("/auth/login").json("""{"login":"a","senha":"b"}"""))
            .andExpect(status().isOk)
    }

    @Test
    fun `rota de gestor recusa motorista com 403`() {
        mockMvc.perform(get("/logs").token("tm"))
            .andExpect(status().isForbidden)
            .andExpect(jsonPath("$.erro").value("Você não tem permissão para acessar este recurso."))
        mockMvc.perform(get("/logs").token("tg")).andExpect(status().isOk)
        mockMvc.perform(get("/diarios").token("tm")).andExpect(status().isForbidden)
        mockMvc.perform(get("/manutencoes").token("tm")).andExpect(status().isForbidden)
    }

    @Test
    fun `rota de motorista recusa gestor com 403`() {
        mockMvc.perform(post("/turnos/abrir").token("tg").json("""{"login":"gestor1"}"""))
            .andExpect(status().isForbidden)
        mockMvc.perform(post("/turnos/abrir").token("tm").json("""{"login":"ana"}"""))
            .andExpect(status().isOk)
    }

    @Test
    fun `rotas novas da 6B sao so do motorista`() {
        mockMvc.perform(post("/diarios/${java.util.UUID.randomUUID()}/fechar").token("tg").json("""{"medidorFinal":10}"""))
            .andExpect(status().isForbidden)
        mockMvc.perform(post("/diarios/${java.util.UUID.randomUUID()}/fechar").token("tm").json("""{"medidorFinal":10}"""))
            .andExpect(status().isOk)
        mockMvc.perform(post("/rastreamento/lote").token("tg").json("""{"diarioId":"x","pontos":[]}"""))
            .andExpect(status().isForbidden)
        mockMvc.perform(post("/rastreamento/lote").token("tm").json("""{"diarioId":"x","pontos":[]}"""))
            .andExpect(status().isOk)
    }

    @Test
    fun `so o motorista envia foto`() {
        val arquivo = org.springframework.mock.web.MockMultipartFile("arquivo", "foto.jpg", "image/jpeg", byteArrayOf(1))
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart("/fotos")
            .file(arquivo).param("tipo", "livre").header("Authorization", "Bearer tg"))
            .andExpect(status().isForbidden)
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart("/fotos")
            .file(arquivo).param("tipo", "livre").header("Authorization", "Bearer tm"))
            .andExpect(status().isOk)
    }

    @Test
    fun `uso das fotos so gestor e leitura das fotos para os dois`() {
        given(fotoService.uso()).willReturn(com.example.sistemaobras.dto.UsoFotosResponse(0, 0, 0.0, 0, 0.0, 0, 0.0))
        given(fotoService.lerImagem(org.mockito.ArgumentMatchers.anyString())).willReturn(FotoService.Imagem(byteArrayOf(1), "image/jpeg", "h"))
        val id = java.util.UUID.randomUUID()
        mockMvc.perform(get("/fotos/uso").token("tm")).andExpect(status().isForbidden)
        mockMvc.perform(get("/fotos/uso").token("tg")).andExpect(status().isOk)
        mockMvc.perform(get("/fotos/$id").token("tm")).andExpect(status().isOk)
        mockMvc.perform(get("/fotos/$id").token("tg")).andExpect(status().isOk)
        mockMvc.perform(get("/diarios/$id/fotos").token("tm")).andExpect(status().isOk)
        mockMvc.perform(get("/fotos/$id")).andExpect(status().isUnauthorized)
    }

    @Test
    fun `motivos de uso servem para gestor e motorista mas exigem token`() {
        mockMvc.perform(get("/motivos-uso").token("tm")).andExpect(status().isOk)
        mockMvc.perform(get("/motivos-uso").token("tg")).andExpect(status().isOk)
        mockMvc.perform(get("/motivos-uso")).andExpect(status().isUnauthorized)
    }

    @Test
    fun `rotas de ambos aceitam os dois perfis`() {
        mockMvc.perform(get("/veiculos/disponiveis").token("tm")).andExpect(status().isOk)
        mockMvc.perform(get("/veiculos/disponiveis").token("tg")).andExpect(status().isOk)
        mockMvc.perform(get("/postos").token("tm")).andExpect(status().isOk)
        mockMvc.perform(get("/checklist/ativo").token("tm")).andExpect(status().isNotFound) // passa da segurança
    }

    @Test
    fun `motorista so ve os proprios dados e gestor ve todos`() {
        mockMvc.perform(get("/abastecimentos/aberto/beto").token("tm"))
            .andExpect(status().isForbidden)
            .andExpect(jsonPath("$.erro").value("Você só pode acessar os seus próprios dados."))
        mockMvc.perform(get("/abastecimentos/aberto/ana").token("tm")).andExpect(status().isOk)
        mockMvc.perform(get("/abastecimentos/aberto/beto").token("tg")).andExpect(status().isOk)
        // rota antiga com status fixo: continua 400, com a mensagem
        mockMvc.perform(post("/diarios/fechar/beto").token("tm").json("""{"medidorFinal":10}"""))
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.erro").value("Você só pode acessar os seus próprios dados."))
    }

    @Test
    fun `com token de motorista vale o login do token e nao o do corpo`() {
        var recebido: AbastecimentoRequest? = null
        given(abastecimentoService.registrar(qualquer())).willAnswer { recebido = it.arguments[0] as AbastecimentoRequest; null }
        mockMvc.perform(post("/abastecimentos").token("tm")
            .json("""{"loginMotorista":"beto","tipoCombustivel":"diesel","litros":10,"valorTotal":60}"""))
            .andExpect(status().isOk)
        assertEquals("ana", recebido?.loginMotorista)
    }

    @Test
    fun `cors aceita so as origens configuradas`() {
        mockMvc.perform(options("/veiculos").header("Origin", "http://localhost:4200")
            .header("Access-Control-Request-Method", "GET")
            .header("Access-Control-Request-Headers", "Authorization"))
            .andExpect(status().isOk)
            .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:4200"))
        mockMvc.perform(options("/veiculos").header("Origin", "http://site-estranho.com")
            .header("Access-Control-Request-Method", "GET"))
            .andExpect(status().isForbidden)
    }

    // ===================== Correção de medidor (gestor) =====================

    private val correcao = """{"medidorFinal":12600,"motivo":"Digitou um zero a mais"}"""

    @Test
    fun `correcao de medidor e so do gestor`() {
        val id = java.util.UUID.randomUUID()
        mockMvc.perform(put("/diarios/$id/medidores").json(correcao)).andExpect(status().isUnauthorized)
        mockMvc.perform(put("/diarios/$id/medidores").token("tm").json(correcao))
            .andExpect(status().isForbidden)
            .andExpect(jsonPath("$.erro").value("Você não tem permissão para acessar este recurso."))
        mockMvc.perform(put("/diarios/$id/medidores").token("tg").json(correcao)).andExpect(status().isOk)
        // PUT /diarios/{id} (edição antes de assinar) continua do motorista.
        mockMvc.perform(put("/diarios/$id").token("tg").json("{}")).andExpect(status().isForbidden)
    }

    @Test
    fun `correcao de medidor valida o corpo com 400 e erro`() {
        val id = java.util.UUID.randomUUID()
        mockMvc.perform(put("/diarios/$id/medidores").token("tg").json("""{"medidorFinal":10}"""))
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.erro").value("Campo 'motivo' é obrigatório."))
        mockMvc.perform(put("/diarios/$id/medidores").token("tg").json("""{"medidorFinal":10,"motivo":"abc"}"""))
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.erro").value("Campo 'motivo' deve ter de 5 a 300 caracteres."))
        mockMvc.perform(put("/diarios/$id/medidores").token("tg").json("""{"medidorInicial":-1,"motivo":"Valor errado"}"""))
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.erro").value("Campo 'medidorInicial' não pode ser negativo."))
    }

    @Test
    fun `resposta da correcao traz o detalhe no mesmo nivel com ajustados e avisos`() {
        val id = java.util.UUID.randomUUID()
        val vizinho = java.util.UUID.randomUUID()
        val detalhe = com.example.sistemaobras.dto.DiarioDetalheResponse(
            id = id, veiculoDescricao = "Caminhão", veiculoPlaca = null, motoristaLogin = "ana", motoristaNome = "Ana",
            medidorInicial = 12500.0, medidorFinal = 12600.0, medidorPercorrido = 100.0, destino = null,
            motivoUsoId = null, observacaoFechamento = null, status = "assinado", abertoEm = null, fechadoEm = null,
            assinadoEm = null, corrigido = true, medidorFinalOriginal = 16000.0, corrigidoPor = "Gestor Um",
            motivoCorrecao = "Digitou um zero a mais"
        )
        given(correcaoMedidorService.corrigir(qualquer(), qualquer())).willReturn(
            com.example.sistemaobras.dto.CorrecaoMedidoresResponse(
                detalhe,
                listOf(com.example.sistemaobras.dto.DiarioAjustadoResponse(vizinho, "medidorInicial", 16000.0, 12600.0)),
                listOf("Diário anterior ainda aberto: não ajustado.")
            )
        )
        mockMvc.perform(put("/diarios/$id/medidores").token("tg").json(correcao))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.id").value(id.toString()))
            .andExpect(jsonPath("$.medidorFinal").value(12600.0))
            .andExpect(jsonPath("$.medidorFinalOriginal").value(16000.0))
            .andExpect(jsonPath("$.corrigido").value(true))
            .andExpect(jsonPath("$.diario").doesNotExist())
            .andExpect(jsonPath("$.diariosAjustados[0].id").value(vizinho.toString()))
            .andExpect(jsonPath("$.diariosAjustados[0].campo").value("medidorInicial"))
            .andExpect(jsonPath("$.diariosAjustados[0].de").value(16000.0))
            .andExpect(jsonPath("$.diariosAjustados[0].para").value(12600.0))
            .andExpect(jsonPath("$.avisos[0]").value("Diário anterior ainda aberto: não ajustado."))
    }
}
