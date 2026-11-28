package br.com.paulo.corridas

/** Configurações que o motorista ajusta na tela do app. */
data class Settings(
    val precoCombustivel: Double = 6.30,   // R$/litro
    val kmPorLitro: Double = 11.0,         // consumo médio do carro
    val manutencaoKm: Double = 0.18,       // óleo, pneus, freio (R$/km)
    val desgasteKm: Double = 0.25,         // depreciação do carro (R$/km)
    val minRsKm: Double = 2.00,            // mínimo bruto por km rodado (busca + viagem)
    val metaLucroHora: Double = 30.0,      // lucro líquido mínimo por hora
    val corridaMinima: Double = 9.0,       // valor mínimo da corrida
    val maxKmBusca: Double = 5.0,          // distância máxima até o passageiro
    val metaDia: Double = 300.0,           // meta de faturamento do dia
) {
    val custoKm get() = (if (kmPorLitro > 0) precoCombustivel / kmPorLitro else 0.0) + manutencaoKm + desgasteKm
}

enum class Veredito { ACEITAR, AVALIAR, RECUSAR }

data class Analise(
    val offer: Offer,
    val custo: Double,
    val lucro: Double,
    val rsKm: Double,
    val rsHora: Double,
    val lucroHora: Double,
    val veredito: Veredito,
    val motivos: List<String>,
)

private val BR = java.util.Locale.forLanguageTag("pt-BR")

object Calculator {

    fun analisar(o: Offer, s: Settings): Analise {
        val km = o.kmTotal
        val horas = o.minTotal / 60.0
        val custo = km * s.custoKm
        val lucro = o.valor - custo
        val rsKm = if (km > 0) o.valor / km else 0.0
        val rsHora = if (horas > 0) o.valor / horas else 0.0
        val lucroHora = if (horas > 0) lucro / horas else 0.0

        val motivos = mutableListOf<String>()
        if (rsKm < s.minRsKm) motivos += "R$/km abaixo de ${fmt(s.minRsKm)}"
        if (lucroHora < s.metaLucroHora) motivos += "lucro/h abaixo de ${fmt(s.metaLucroHora)}"
        if (o.valor < s.corridaMinima) motivos += "corrida abaixo de ${fmt(s.corridaMinima)}"
        if (o.buscaKm > s.maxKmBusca) motivos += "busca longa (${km1(o.buscaKm)} km)"
        if (o.paradas > 0) motivos += "${o.paradas} parada(s) - tempo pode aumentar"

        val graves = lucro <= 0 ||
            rsKm < s.minRsKm * 0.8 ||
            lucroHora < s.metaLucroHora * 0.6 ||
            o.buscaKm > s.maxKmBusca * 1.5

        // Paradas sozinhas não reprovam a corrida, só avisam.
        val reprovacoes = motivos.count { !it.contains("parada") }
        val veredito = when {
            graves -> Veredito.RECUSAR
            reprovacoes == 0 -> Veredito.ACEITAR
            else -> Veredito.AVALIAR
        }
        return Analise(o, custo, lucro, rsKm, rsHora, lucroHora, veredito, motivos)
    }

    fun fmt(v: Double) = "R$ " + String.format(BR, "%,.2f", v)
    fun km1(v: Double) = String.format(BR, "%.1f", v)
}
