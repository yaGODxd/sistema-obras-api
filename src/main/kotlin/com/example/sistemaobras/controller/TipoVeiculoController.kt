package com.example.sistemaobras.controller

import com.example.sistemaobras.dto.TipoVeiculoResponse
import com.example.sistemaobras.service.VeiculoService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@Tag(name = "Tipos de veículo", description = "Tipos usados no cadastro de veículo (campo tipoId).")
@RestController
@RequestMapping("/tipos-veiculo")
class TipoVeiculoController(
    private val veiculoService: VeiculoService
) {

    // Rota nova: só gestor. Lista vazia devolve [].
    @Operation(
        summary = "Listar tipos de veículo (gestor)",
        description = "Devolve [{id, nome, medidor}] ordenado por nome. id é o UUID usado em tipoId " +
            "no POST /veiculos; medidor é o texto do banco."
    )
    @GetMapping
    fun listar(): ResponseEntity<List<TipoVeiculoResponse>> =
        ResponseEntity.ok(veiculoService.listarTiposVeiculo())
}
