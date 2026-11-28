package br.com.paulo.corridas

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.os.Build
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.provider.Settings as AndroidSettings
import android.text.InputType
import android.util.TypedValue
import android.view.View
import android.widget.*

class MainActivity : Activity() {

    private lateinit var store: Store
    private lateinit var raiz: LinearLayout
    private val campos = linkedMapOf<String, EditText>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = Store(this)
        raiz = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(32))
        }
        setContentView(ScrollView(this).apply { setBackgroundColor(Color.parseColor("#F4F5F7")); addView(raiz) })
    }

    override fun onResume() {
        super.onResume()
        montar()
    }

    private fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    private fun servicoAtivo(): Boolean {
        val lista = AndroidSettings.Secure.getString(contentResolver, AndroidSettings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: ""
        return lista.contains("$packageName/") && lista.contains("CorridaService")
    }

    // ------------------------------------------------------------ helpers de UI

    private fun cartao(titulo: String): LinearLayout {
        val c = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = GradientDrawable().apply { setColor(Color.WHITE); cornerRadius = dp(14).toFloat() }
        }
        c.addView(txt(titulo, 18f, true))
        raiz.addView(c, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) })
        return c
    }

    private fun txt(t: String, sp: Float = 15f, negrito: Boolean = false, cor: Int = Color.parseColor("#1F2328")) =
        TextView(this).apply {
            text = t; setTextSize(TypedValue.COMPLEX_UNIT_SP, sp); setTextColor(cor)
            if (negrito) setTypeface(typeface, Typeface.BOLD)
            setPadding(0, dp(3), 0, dp(3))
        }

    private fun botao(t: String, cor: Int = Color.parseColor("#1F2328"), acao: () -> Unit) = Button(this).apply {
        text = t; isAllCaps = false; setTextColor(Color.WHITE)
        background = GradientDrawable().apply { setColor(cor); cornerRadius = dp(10).toFloat() }
        setOnClickListener { acao() }
    }

    private fun linhaBotoes(vararg bs: Button) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        setPadding(0, dp(8), 0, 0)
        bs.forEachIndexed { i, b ->
            addView(b, LinearLayout.LayoutParams(0, dp(46), 1f).apply { if (i > 0) marginStart = dp(8) })
        }
    }

    private fun campo(c: LinearLayout, chave: String, rotulo: String, valor: Double, dica: String) {
        c.addView(txt(rotulo, 14f, true).apply { setPadding(0, dp(10), 0, 0) })
        val e = EditText(this).apply {
            // Aceita vírgula ou ponto, mantendo o teclado numérico.
            keyListener = android.text.method.DigitsKeyListener.getInstance("0123456789.,")
            setRawInputType(InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL)
            setText(String.format(java.util.Locale.US, "%.2f", valor).replace('.', ','))
            setSelectAllOnFocus(true)
        }
        c.addView(e)
        c.addView(txt(dica, 12f, cor = Color.parseColor("#6B7280")))
        campos[chave] = e
    }

    /** Aceita "6,30", "6.30" ou "1.000,50"; o último separador é o decimal. */
    private fun lerCampo(k: String, def: Double): Double {
        val t = campos[k]?.text?.toString()?.trim()?.replace(',', '.') ?: return def
        val i = t.lastIndexOf('.')
        val limpo = if (i < 0) t else t.substring(0, i).replace(".", "") + "." + t.substring(i + 1)
        return limpo.toDoubleOrNull() ?: def
    }

    // ------------------------------------------------------------ telas

    private fun montar() {
        raiz.removeAllViews()
        campos.clear()
        val s = store.settings()

        raiz.addView(txt("Corrida Certa", 26f, true).apply { setPadding(0, 0, 0, dp(10)) })

        // ---- Botão grande de ligar/desligar
        val ligado = store.ligado
        raiz.addView(Button(this).apply {
            text = if (ligado) "⏻  LIGADO" else "⏻  DESLIGADO"
            isAllCaps = false
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f)
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.WHITE)
            stateListAnimator = null
            background = GradientDrawable().apply {
                setColor(Color.parseColor(if (ligado) "#22C55E" else "#6B7280"))
                cornerRadius = dp(20).toFloat()
            }
            setOnClickListener {
                store.ligado = !store.ligado
                CorridaService.instance?.aplicarLigado()
                android.service.quicksettings.TileService.requestListeningState(
                    this@MainActivity, ComponentName(this@MainActivity, CorridaTile::class.java))
                montar()
            }
        }, LinearLayout.LayoutParams(-1, dp(72)).apply { bottomMargin = dp(6) })
        raiz.addView(txt(
            if (ligado) "O balão aparece nas ofertas da Uber." else "Leitor pausado: o balão não aparece.",
            13f, cor = Color.parseColor("#6B7280")).apply { textAlignment = View.TEXT_ALIGNMENT_CENTER })
        if (Build.VERSION.SDK_INT >= 33) {
            raiz.addView(botao("Adicionar atalho na barra de notificações", Color.parseColor("#374151")) {
                val sbm = getSystemService(android.app.StatusBarManager::class.java)
                sbm.requestAddTileService(
                    ComponentName(this, CorridaTile::class.java), "Corrida Certa",
                    android.graphics.drawable.Icon.createWithResource(this, R.drawable.ic_tile),
                    mainExecutor
                ) { }
            }, LinearLayout.LayoutParams(-1, dp(46)).apply { topMargin = dp(6); bottomMargin = dp(12) })
        } else {
            raiz.addView(txt("Dica: adicione o atalho \"Corrida Certa\" editando os botões da barra de notificações.",
                12f, cor = Color.parseColor("#6B7280")).apply { setPadding(0, dp(4), 0, dp(12)) })
        }

        // ---- Status
        val ativo = servicoAtivo()
        cartao("Leitor de corridas").apply {
            addView(txt(if (ativo) "🟢 Ativo — o balão aparece sobre a Uber" else "🔴 Desativado",
                16f, true, if (ativo) Color.parseColor("#1B873F") else Color.parseColor("#C62828")))
            if (!ativo) addView(txt(
                "Toque em \"Ativar\" e ligue \"Corrida Certa\" em Acessibilidade > Apps instalados.\n" +
                    "Se aparecer \"Configuração restrita\": vá em Configurações > Apps > Corrida Certa > ⋮ (canto superior) > " +
                    "\"Permitir configurações restritas\" e tente de novo.", 13f, cor = Color.parseColor("#6B7280")))
            addView(linhaBotoes(
                botao(if (ativo) "Acessibilidade" else "Ativar", Color.parseColor("#2563EB")) {
                    startActivity(Intent(AndroidSettings.ACTION_ACCESSIBILITY_SETTINGS))
                },
                botao("Testar balão") {
                    val svc = CorridaService.instance
                    if (svc == null) Toast.makeText(this@MainActivity, "Ative o leitor primeiro", Toast.LENGTH_LONG).show()
                    else { svc.mostrarTeste(); Toast.makeText(this@MainActivity, "Balão de teste exibido (some em 6 s)", Toast.LENGTH_SHORT).show() }
                }
            ))
        }

        // ---- Hoje
        val hoje = store.registrosHoje()
        val fat = hoje.sumOf { it.valor }
        val lucro = hoje.sumOf { it.lucro }
        val km = hoje.sumOf { it.km }
        val min = hoje.sumOf { it.min }
        val pct = if (s.metaDia > 0) (fat / s.metaDia * 100).toInt() else 0
        cartao("Hoje").apply {
            addView(txt("${Calculator.fmt(fat)} de ${Calculator.fmt(s.metaDia)}  ($pct%)", 20f, true))
            addView(ProgressBar(this@MainActivity, null, android.R.attr.progressBarStyleHorizontal).apply {
                max = 100; progress = pct.coerceIn(0, 100)
            })
            val falta = (s.metaDia - fat).coerceAtLeast(0.0)
            addView(txt(if (falta > 0) "Faltam ${Calculator.fmt(falta)} para a meta" else "🎉 Meta do dia batida!"))
            addView(txt("Corridas: ${hoje.size}   •   Km: ${Calculator.km1(km)}   •   Tempo: ${min / 60}h${"%02d".format(min % 60)}"))
            addView(txt("Lucro estimado: ${Calculator.fmt(lucro)}" +
                (if (min > 0) "   •   ${Calculator.fmt(lucro / (min / 60.0))}/h" else "")))
            addView(txt("O tempo conta só busca + viagem das corridas registradas.", 12f, cor = Color.parseColor("#6B7280")))
            addView(linhaBotoes(
                botao("Desfazer última", Color.parseColor("#6B7280")) { store.desfazerUltima(); montar() },
                botao("Zerar dia", Color.parseColor("#C62828")) {
                    android.app.AlertDialog.Builder(this@MainActivity)
                        .setMessage("Apagar as corridas de hoje?")
                        .setPositiveButton("Apagar") { _, _ -> store.zerarDia(); montar() }
                        .setNegativeButton("Cancelar", null).show()
                }
            ))
        }

        // ---- Configurações
        cartao("Configurações").apply {
            addView(txt("Custo atual por km: ${Calculator.fmt(s.custoKm)}", 15f, true, Color.parseColor("#2563EB")))
            campo(this, "precoCombustivel", "Preço do combustível (R$/litro)", s.precoCombustivel, "")
            campo(this, "kmPorLitro", "Consumo médio do carro (km/l)", s.kmPorLitro, "Na cidade, com ar ligado")
            campo(this, "manutencaoKm", "Manutenção (R$/km)", s.manutencaoKm, "Óleo, pneus, freios, revisões")
            campo(this, "desgasteKm", "Desgaste / depreciação (R$/km)", s.desgasteKm, "Quanto o carro perde de valor por km")
            campo(this, "minRsKm", "Mínimo por km rodado (R$/km bruto)", s.minRsKm, "Conta busca + viagem")
            campo(this, "metaLucroHora", "Meta de lucro por hora (R$/h)", s.metaLucroHora, "Lucro líquido, já tirando o custo")
            campo(this, "corridaMinima", "Valor mínimo da corrida (R$)", s.corridaMinima, "")
            campo(this, "maxKmBusca", "Distância máxima até o passageiro (km)", s.maxKmBusca, "")
            campo(this, "metaDia", "Meta de faturamento do dia (R$)", s.metaDia, "")
            addView(linhaBotoes(botao("Salvar", Color.parseColor("#1B873F")) {
                val n = Settings(
                    precoCombustivel = lerCampo("precoCombustivel", s.precoCombustivel),
                    kmPorLitro = lerCampo("kmPorLitro", s.kmPorLitro),
                    manutencaoKm = lerCampo("manutencaoKm", s.manutencaoKm),
                    desgasteKm = lerCampo("desgasteKm", s.desgasteKm),
                    minRsKm = lerCampo("minRsKm", s.minRsKm),
                    metaLucroHora = lerCampo("metaLucroHora", s.metaLucroHora),
                    corridaMinima = lerCampo("corridaMinima", s.corridaMinima),
                    maxKmBusca = lerCampo("maxKmBusca", s.maxKmBusca),
                    metaDia = lerCampo("metaDia", s.metaDia),
                )
                store.salvar(n)
                Toast.makeText(this@MainActivity, "Salvo! Custo/km: ${Calculator.fmt(n.custoKm)}", Toast.LENGTH_SHORT).show()
                montar()
            }))
            addView(txt("Regra do balão: ✅ passa em tudo  •  ⚠️ falha em algum critério  •  " +
                "❌ prejuízo, R$/km < 80% do mínimo, lucro/h < 60% da meta ou busca muito longa.",
                12f, cor = Color.parseColor("#6B7280")))
        }

        // ---- Diagnóstico
        cartao("Diagnóstico").apply {
            addView(txt("Se o balão não aparecer, ligue o diagnóstico, receba uma oferta na Uber e " +
                "me mande o texto capturado abaixo.", 13f, cor = Color.parseColor("#6B7280")))
            addView(Switch(this@MainActivity).apply {
                text = "Guardar textos lidos da Uber"
                isChecked = store.diagnosticoAtivo
                setOnCheckedChangeListener { _, v -> store.diagnosticoAtivo = v }
            })
            val capturado = store.ultimosTextos
            addView(txt(if (capturado.isBlank()) "(nada capturado ainda)" else capturado, 12f,
                cor = Color.parseColor("#374151")).apply { setTextIsSelectable(true) })
            val oferta = OfferParser.parse(capturado.lines())
            if (capturado.isNotBlank()) addView(txt(
                if (oferta != null) "✅ Leitura OK: ${Calculator.fmt(oferta.valor)}, ${Calculator.km1(oferta.kmTotal)} km, ${oferta.minTotal} min"
                else "❌ Não reconheci uma oferta nesse texto", 13f, true))
            addView(linhaBotoes(
                botao("Copiar texto", Color.parseColor("#2563EB")) {
                    (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager)
                        .setPrimaryClip(ClipData.newPlainText("diagnostico", capturado))
                    Toast.makeText(this@MainActivity, "Copiado", Toast.LENGTH_SHORT).show()
                },
                botao("Atualizar", Color.parseColor("#6B7280")) { montar() }
            ))
        }

        raiz.addView(txt("O app só lê a tela e sugere. Ele não aceita nem recusa corridas por você.",
            12f, cor = Color.parseColor("#6B7280")).apply { textAlignment = View.TEXT_ALIGNMENT_CENTER })
    }
}
