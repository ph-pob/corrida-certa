package br.com.paulo.corridas

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/** Corrida registrada no dia (quando o motorista toca em "Aceitei"). */
data class Registro(val valor: Double, val km: Double, val min: Int, val lucro: Double, val hora: Long)

/** Guarda configurações, corridas do dia e o diagnóstico. */
class Store(ctx: Context) {
    private val p = ctx.applicationContext.getSharedPreferences("corridas", Context.MODE_PRIVATE)

    // ---------- Configurações ----------
    fun settings(): Settings {
        val d = Settings()
        fun g(k: String, def: Double) = p.getFloat(k, def.toFloat()).toDouble()
        return Settings(
            precoCombustivel = g("precoCombustivel", d.precoCombustivel),
            kmPorLitro = g("kmPorLitro", d.kmPorLitro),
            manutencaoKm = g("manutencaoKm", d.manutencaoKm),
            desgasteKm = g("desgasteKm", d.desgasteKm),
            minRsKm = g("minRsKm", d.minRsKm),
            metaLucroHora = g("metaLucroHora", d.metaLucroHora),
            corridaMinima = g("corridaMinima", d.corridaMinima),
            maxKmBusca = g("maxKmBusca", d.maxKmBusca),
            metaDia = g("metaDia", d.metaDia),
        )
    }

    fun salvar(s: Settings) {
        p.edit()
            .putFloat("precoCombustivel", s.precoCombustivel.toFloat())
            .putFloat("kmPorLitro", s.kmPorLitro.toFloat())
            .putFloat("manutencaoKm", s.manutencaoKm.toFloat())
            .putFloat("desgasteKm", s.desgasteKm.toFloat())
            .putFloat("minRsKm", s.minRsKm.toFloat())
            .putFloat("metaLucroHora", s.metaLucroHora.toFloat())
            .putFloat("corridaMinima", s.corridaMinima.toFloat())
            .putFloat("maxKmBusca", s.maxKmBusca.toFloat())
            .putFloat("metaDia", s.metaDia.toFloat())
            .apply()
    }

    // ---------- Corridas do dia ----------
    private fun chaveHoje() = "dia_" + LocalDate.now().toString()

    fun registrosHoje(): List<Registro> {
        val arr = JSONArray(p.getString(chaveHoje(), "[]"))
        return (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            Registro(o.getDouble("v"), o.getDouble("km"), o.getInt("min"), o.getDouble("l"), o.getLong("t"))
        }
    }

    private fun gravar(lista: List<Registro>) {
        val arr = JSONArray()
        lista.forEach {
            arr.put(JSONObject().put("v", it.valor).put("km", it.km).put("min", it.min).put("l", it.lucro).put("t", it.hora))
        }
        p.edit().putString(chaveHoje(), arr.toString()).apply()
    }

    fun registrar(a: Analise) = gravar(
        registrosHoje() + Registro(a.offer.valor, a.offer.kmTotal, a.offer.minTotal, a.lucro, System.currentTimeMillis())
    )

    fun desfazerUltima() = gravar(registrosHoje().dropLast(1))
    fun zerarDia() = gravar(emptyList())

    // ---------- Liga/desliga ----------
    var ligado: Boolean
        get() = p.getBoolean("ligado", true)
        set(v) = p.edit().putBoolean("ligado", v).apply()

    // ---------- Diagnóstico ----------
    var ultimosTextos: String
        get() = p.getString("diag", "") ?: ""
        set(v) = p.edit().putString("diag", v).apply()

    var diagnosticoAtivo: Boolean
        get() = p.getBoolean("diagAtivo", false)
        set(v) = p.edit().putBoolean("diagAtivo", v).apply()
}
