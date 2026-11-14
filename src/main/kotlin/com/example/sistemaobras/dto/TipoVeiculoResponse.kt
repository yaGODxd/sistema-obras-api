package com.example.sistemaobras.dto

// GET /tipos-veiculo: o front monta o campo "Tipo" do cadastro de veículo com isto.
// medidor vem como está no banco (texto do enum de tipo_veiculo).
data class TipoVeiculoResponse(
    val id: String,
    val nome: String,
    val medidor: String
)
