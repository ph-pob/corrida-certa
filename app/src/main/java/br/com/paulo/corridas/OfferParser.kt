package br.com.paulo.corridas

/** Dados de uma oferta de corrida lidos da tela da Uber. */
data class Offer(
    val valor: Double,
    val buscaMin: Int,
    val buscaKm: Double,
    val viagemMin: Int,
    val viagemKm: Double,
    val categoria: String?,
    val dinamico: Double?,
    val uberRsKm: Double?,
    val paradas: Int,
    val exclusivo: Boolean,
) {
    val kmTotal get() = buscaKm + viagemKm
    val minTotal get() = buscaMin + viagemMin
    /** Assinatura usada para não recalcular a mesma oferta várias vezes. */
    val assinatura get() = "$valor|$buscaKm|$viagemKm|$buscaMin|$viagemMin"
}

/**
 * Lê os textos do card de oferta da Uber, por exemplo:
 *   "UberX", "Exclusivo", "R$ 12,25", "Est. de R$5,57/km", "+R$ 5,75 incluído",
 *   "5 min • 0.7 km", "Rua Mariana...", "6 minutos • 1.5 km", "1 parada"
 */
object OfferParser {

    private val reTrecho = Regex("""((?:\d+\s*h(?:oras?)?\s*)?(?:\d+\s*min(?:utos?)?)?)\s*[•·]\s*(\d+(?:[.,]\d+)?)\s*km""", RegexOption.IGNORE_CASE)
    // Versões "soltas", usadas quando a Uber separa os textos em vários pedaços.
    private val reValorSolto = Regex("""(?<![+\d,.])R\$\s*(?:\|\s*)?(\d{1,4}(?:\.\d{3})*,\d{2})(?!\s*(?:\|\s*)?/\s*km)""")
    private val reTrechoSolto = Regex("""((?:\d+\s*h(?:oras?)?\s*)?\d+\s*min(?:utos?)?)(?:\s*[•·|]\s*){0,3}\s*(\d+(?:[.,]\d+)?)\s*km""", RegexOption.IGNORE_CASE)
    private val reHoras = Regex("""(\d+)\s*h""", RegexOption.IGNORE_CASE)
    private val reMin = Regex("""(\d+)\s*min""", RegexOption.IGNORE_CASE)
    private val reDinamico = Regex("""\+\s?R\$\s?(\d+(?:,\d{2})?)\s*inclu""", RegexOption.IGNORE_CASE)
    private val reUberKm = Regex("""R\$\s?(\d+,\d{2})\s*/\s*km""", RegexOption.IGNORE_CASE)
    private val reParadas = Regex("""(\d+)\s*parada""", RegexOption.IGNORE_CASE)
    private val categorias = listOf(
        "UberX", "Comfort", "Black", "Flash", "Moto", "Juntos", "Priority",
        "Prioridade", "XL", "Bag", "Pet", "Envios", "Taxi", "Táxi"
    )

    private fun normaliza(s: String) =
        s.replace(' ', ' ').replace(' ', ' ').replace(Regex("\\s+"), " ").trim()

    private fun moeda(s: String) = s.replace(".", "").replace(",", ".").toDouble()

    private fun duracaoMin(s: String): Int? {
        val h = reHoras.find(s)?.groupValues?.get(1)?.toInt() ?: 0
        val m = reMin.find(s)?.groupValues?.get(1)?.toInt() ?: 0
        return if (h == 0 && m == 0 && !s.contains("0")) null else h * 60 + m
    }

    /** Retorna a oferta, ou null se os textos não forem de um card de corrida. */
    fun parse(textosBrutos: List<String>): Offer? {
        val textos = textosBrutos.map(::normaliza).filter { it.isNotEmpty() }
        val tudo = textos.joinToString("\n")

        // Texto todo numa linha só, com " | " separando os pedaços.
        val junto = textos.joinToString(" | ")

        val valor = (reValorSolto.findAll(junto).firstOrNull { m ->
                // ignora "+R$ 5,75 incluído"
                val antes = junto.substring(0, m.range.first).trimEnd().trimEnd('|').trimEnd()
                !antes.endsWith("+") && !antes.endsWith("de", ignoreCase = true)
            }?.groupValues?.get(1))
            ?.let(::moeda) ?: return null

        // Primeiro tenta linha a linha; se a Uber separou os pedaços, tenta no texto junto.
        fun trechosDe(linhas: List<String>, re: Regex) = linhas.flatMap { linha ->
            re.findAll(linha).mapNotNull { m ->
                val dur = duracaoMin(m.groupValues[1]) ?: return@mapNotNull null
                val km = m.groupValues[2].replace(",", ".").toDouble()
                dur to km
            }.toList()
        }
        var trechos = trechosDe(textos, reTrecho)
        if (trechos.size < 2) trechos = trechosDe(listOf(junto), reTrechoSolto)
        if (trechos.size < 2) return null
        val busca = trechos.first()
        val viagem = trechos.last()

        val categoria = textos.firstOrNull { t -> categorias.any { it.equals(t, ignoreCase = true) } }
        val dinamico = reDinamico.find(tudo)?.groupValues?.get(1)?.let(::moeda)
        val uberKm = reUberKm.find(tudo)?.groupValues?.get(1)?.let(::moeda)
        val paradas = reParadas.find(tudo)?.groupValues?.get(1)?.toInt() ?: 0
        val exclusivo = textos.any { it.equals("Exclusivo", ignoreCase = true) }

        return Offer(
            valor = valor,
            buscaMin = busca.first, buscaKm = busca.second,
            viagemMin = viagem.first, viagemKm = viagem.second,
            categoria = categoria, dinamico = dinamico, uberRsKm = uberKm,
            paradas = paradas, exclusivo = exclusivo,
        )
    }
}
