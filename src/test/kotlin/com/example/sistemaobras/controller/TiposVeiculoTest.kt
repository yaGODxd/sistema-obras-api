package com.example.sistemaobras.controller

import com.example.sistemaobras.dto.TipoVeiculoResponse
import com.example.sistemaobras.repository.*
import com.example.sistemaobras.security.JwtService
import com.example.sistemaobras.security.SecurityConfig
import com.example.sistemaobras.service.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.BDDMockito.given
import org.mockito.Mockito
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest
import org.springframework.context.annotation.Import
import org.springframework.test.context.TestPropertySource
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.content
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.util.UUID
import kotlin.test.assertEquals

// GET /tipos-veiculo (rota nova, só gestor) com o interruptor LIGADO.
@WebMvcTest
@Import(SecurityConfig::class)
@TestPropertySource(properties = ["app.seguranca.exigir-jwt=true"])
class TiposVeiculoTest {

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

    @Test
    fun `devolve id, nome e medidor`() {
        val idCaminhao = UUID.randomUUID().toString()
        val idRetro = UUID.randomUUID().toString()
        given(veiculoService.listarTiposVeiculo()).willReturn(listOf(
            TipoVeiculoResponse(idCaminhao, "Caminhão", "km"),
            TipoVeiculoResponse(idRetro, "Retroescavadeira", "horas")
        ))
        mockMvc.perform(get("/tipos-veiculo").header("Authorization", "Bearer tg"))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.length()").value(2))
            .andExpect(jsonPath("$[0].id").value(idCaminhao))
            .andExpect(jsonPath("$[0].nome").value("Caminhão"))
            .andExpect(jsonPath("$[0].medidor").value("km"))
            .andExpect(jsonPath("$[1].id").value(idRetro))
            .andExpect(jsonPath("$[1].medidor").value("horas"))
            .andExpect(jsonPath("$[0].length()").value(3))
    }

    @Test
    fun `lista vazia devolve colchetes`() {
        given(veiculoService.listarTiposVeiculo()).willReturn(emptyList())
        mockMvc.perform(get("/tipos-veiculo").header("Authorization", "Bearer tg"))
            .andExpect(status().isOk)
            .andExpect(content().json("[]"))
    }

    @Test
    fun `sem token 401 e motorista 403`() {
        mockMvc.perform(get("/tipos-veiculo"))
            .andExpect(status().isUnauthorized)
            .andExpect(jsonPath("$.erro").value("Não autenticado. Faça login novamente."))
        mockMvc.perform(get("/tipos-veiculo").header("Authorization", "Bearer tm"))
            .andExpect(status().isForbidden)
            .andExpect(jsonPath("$.erro").value("Você não tem permissão para acessar este recurso."))
    }

    @Test
    fun `service converte a consulta e ordena por nome em portugues`() {
        val repo = Mockito.mock(VeiculoRepository::class.java)
        given(repo.listarTipos()).willReturn(listOf(
            arrayOf<Any?>("id-van", "Van", "km"),
            arrayOf<Any?>("id-carro", "Carro", "km"),
            arrayOf<Any?>("id-cam", "Caminhão", "km"),
            arrayOf<Any?>("id-oni", "ônibus", "horas")
        ))
        val tipos = VeiculoService(repo).listarTiposVeiculo()
        assertEquals(listOf("Caminhão", "Carro", "ônibus", "Van"), tipos.map { it.nome })
        assertEquals(TipoVeiculoResponse("id-oni", "ônibus", "horas"), tipos[2])
    }
}
