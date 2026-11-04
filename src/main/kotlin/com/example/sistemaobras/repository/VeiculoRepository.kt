package com.example.sistemaobras.repository

import com.example.sistemaobras.entity.Veiculo
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.stereotype.Repository
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

@Repository
interface VeiculoRepository : JpaRepository<Veiculo, UUID> {

    @Query(value = "SELECT * FROM veiculos WHERE status != 'inativo' ORDER BY descricao", nativeQuery = true)
    fun findAllAtivos(): List<Veiculo>

    @Query(value = "SELECT * FROM veiculos WHERE status = 'disponivel' ORDER BY descricao", nativeQuery = true)
    fun findDisponiveis(): List<Veiculo>

    @Query(
        value = """
            SELECT 
                v.id, tv.nome as tipo_nome, tv.medidor as tipo_medidor,
                v.placa, v.descricao, v.status, v.medidor_atual,
                u.id as motorista_id, u.nome_completo as motorista_nome,
                u.login as motorista_login, d.aberto_em as diario_aberto_em
            FROM veiculos v
            INNER JOIN tipo_veiculo tv ON tv.id = v.tipo_id
            INNER JOIN diarios_bordo d ON d.veiculo_id = v.id AND d.status = 'aberto'
            INNER JOIN usuarios u ON u.id = d.usuario_id
            ORDER BY d.aberto_em DESC
        """,
        nativeQuery = true
    )
    fun findEmUso(): List<Array<Any>>

    @Modifying
    @Transactional
    @Query(
        value = """
        INSERT INTO veiculos (tipo_id, placa, descricao, status, medidor_atual,
            marca, modelo, ano, cor, renavam, chassi, comboio)
        VALUES (CAST(:tipoId AS uuid), :placa, :descricao, 'disponivel', :medidorAtual,
            :marca, :modelo, :ano, :cor, :renavam, :chassi, :comboio)
    """,
        nativeQuery = true
    )
    fun inserirVeiculo(
        @org.springframework.data.repository.query.Param("tipoId") tipoId: String,
        @org.springframework.data.repository.query.Param("placa") placa: String?,
        @org.springframework.data.repository.query.Param("descricao") descricao: String,
        @org.springframework.data.repository.query.Param("medidorAtual") medidorAtual: Double,
        @org.springframework.data.repository.query.Param("marca") marca: String? = null,
        @org.springframework.data.repository.query.Param("modelo") modelo: String? = null,
        @org.springframework.data.repository.query.Param("ano") ano: Int? = null,
        @org.springframework.data.repository.query.Param("cor") cor: String? = null,
        @org.springframework.data.repository.query.Param("renavam") renavam: String? = null,
        @org.springframework.data.repository.query.Param("chassi") chassi: String? = null,
        @org.springframework.data.repository.query.Param("comboio") comboio: Boolean = false
    )

    @Modifying
    @Transactional
    @Query(
        value = """
        UPDATE veiculos SET
            placa = :placa,
            descricao = :descricao,
            marca = :marca,
            modelo = :modelo,
            ano = :ano,
            cor = :cor,
            renavam = :renavam,
            chassi = :chassi,
            comboio = :comboio,
            atualizado_em = NOW()
        WHERE id = CAST(:id AS uuid)
    """,
        nativeQuery = true
    )
    fun atualizarVeiculo(
        @org.springframework.data.repository.query.Param("id") id: String,
        @org.springframework.data.repository.query.Param("placa") placa: String?,
        @org.springframework.data.repository.query.Param("descricao") descricao: String,
        @org.springframework.data.repository.query.Param("marca") marca: String? = null,
        @org.springframework.data.repository.query.Param("modelo") modelo: String? = null,
        @org.springframework.data.repository.query.Param("ano") ano: Int? = null,
        @org.springframework.data.repository.query.Param("cor") cor: String? = null,
        @org.springframework.data.repository.query.Param("renavam") renavam: String? = null,
        @org.springframework.data.repository.query.Param("chassi") chassi: String? = null,
        @org.springframework.data.repository.query.Param("comboio") comboio: Boolean = false
    )

    @Modifying
    @Transactional
    @Query(
        value = "UPDATE veiculos SET status = 'inativo', atualizado_em = NOW() WHERE id = CAST(:id AS uuid)",
        nativeQuery = true
    )
    fun inativarVeiculo(@org.springframework.data.repository.query.Param("id") id: String)

    @Modifying
    @Transactional
    @Query(
        value = "UPDATE veiculos SET status = CAST(:status AS status_veiculo) WHERE id = CAST(:id AS uuid)",
        nativeQuery = true
    )
    fun atualizarStatus(
        @org.springframework.data.repository.query.Param("id") id: String,
        @org.springframework.data.repository.query.Param("status") status: String
    )

    @Query(value = "SELECT * FROM veiculos WHERE comboio = true AND status != 'inativo' ORDER BY descricao", nativeQuery = true)
    fun findComboios(): List<Veiculo>

    @Query(
        value = """
        SELECT 
            u.id, u.nome_completo, u.login, u.foto_perfil,
            COUNT(d.id) as total_usos,
            MAX(d.aberto_em) as ultimo_uso
        FROM diarios_bordo d
        INNER JOIN usuarios u ON u.id = d.usuario_id
        WHERE d.veiculo_id = CAST(:veiculoId AS uuid)
        GROUP BY u.id, u.nome_completo, u.login, u.foto_perfil
        ORDER BY total_usos DESC
        LIMIT 1
    """,
        nativeQuery = true
    )
    fun findMotoristaMaisUsou(
        @org.springframework.data.repository.query.Param("veiculoId") veiculoId: String
    ): List<Array<Any>>

    @Query(
        value = """
        SELECT 
            u.id, u.nome_completo, u.login, u.foto_perfil, d.aberto_em
        FROM diarios_bordo d
        INNER JOIN usuarios u ON u.id = d.usuario_id
        WHERE d.veiculo_id = CAST(:veiculoId AS uuid)
        ORDER BY d.aberto_em DESC
        LIMIT 1
    """,
        nativeQuery = true
    )
    fun findUltimoMotorista(
        @org.springframework.data.repository.query.Param("veiculoId") veiculoId: String
    ): List<Array<Any>>

    // Status de todos os veículos (inclusive inativos) com a mesma placa normalizada.
    // ignorarId: o próprio veículo na edição.
    @Query(
        value = """
        SELECT CAST(status AS text) FROM veiculos
        WHERE upper(regexp_replace(placa, '[^A-Za-z0-9]', '', 'g')) = :placa
        AND (CAST(:ignorarId AS uuid) IS NULL OR id <> CAST(:ignorarId AS uuid))
        """,
        nativeQuery = true
    )
    fun statusDosVeiculosComPlaca(
        @org.springframework.data.repository.query.Param("placa") placa: String,
        @org.springframework.data.repository.query.Param("ignorarId") ignorarId: String?
    ): List<String>

    // Tipos de veículo (id, nome, medidor) numa consulta só, para montar as listas.
    @Query(value = "SELECT CAST(id AS text), nome, CAST(medidor AS text) FROM tipo_veiculo", nativeQuery = true)
    fun listarTipos(): List<Array<Any?>>

    // Placa comparada sem traço/espaço e em maiúsculas. Veículo inativo não conta
    // (não há como reativar pela API). ignorarId: o próprio veículo na edição.
    @Query(
        value = """
        SELECT COUNT(*) FROM veiculos
        WHERE upper(regexp_replace(placa, '[^A-Za-z0-9]', '', 'g')) = :placa
        AND status != 'inativo'
        AND (CAST(:ignorarId AS uuid) IS NULL OR id <> CAST(:ignorarId AS uuid))
        """,
        nativeQuery = true
    )
    fun contarPorPlaca(
        @org.springframework.data.repository.query.Param("placa") placa: String,
        @org.springframework.data.repository.query.Param("ignorarId") ignorarId: String?
    ): Long

    // Correção de medidor: trava o veículo até o fim da transação. [0] descricao, [1] medidor_atual.
    @Query(value = "SELECT descricao, medidor_atual FROM veiculos WHERE id = CAST(:id AS uuid) FOR UPDATE", nativeQuery = true)
    fun travarParaCorrecao(@org.springframework.data.repository.query.Param("id") id: String): List<Array<Any?>>

    @Modifying
    @Query(
        value = "UPDATE veiculos SET medidor_atual = CAST(:medidor AS numeric), atualizado_em = :agora WHERE id = CAST(:id AS uuid)",
        nativeQuery = true
    )
    fun atualizarMedidorAtual(
        @org.springframework.data.repository.query.Param("id") id: String,
        @org.springframework.data.repository.query.Param("medidor") medidor: java.math.BigDecimal,
        @org.springframework.data.repository.query.Param("agora") agora: java.time.LocalDateTime
    ): Int
}
