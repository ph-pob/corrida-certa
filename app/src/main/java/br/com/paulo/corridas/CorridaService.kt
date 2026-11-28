package br.com.paulo.corridas

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

/**
 * Serviço de acessibilidade: lê o card de oferta da Uber e mostra um balão
 * com o cálculo por cima. Não toca em nada no app da Uber.
 */
class CorridaService : AccessibilityService() {

    companion object {
        val PACOTES = setOf("com.ubercab.driver")
        var instance: CorridaService? = null
            private set
        private const val TEMPO_APOS_SUMIR = 6000L
    }

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var store: Store
    private lateinit var wm: WindowManager

    private var balao: LinearLayout? = null
    private var params: WindowManager.LayoutParams? = null
    private var analiseAtual: Analise? = null
    private var ultimaVistaEm = 0L
    private val registradas = mutableSetOf<String>()

    private val varrer = Runnable { varrerTela() }
    private val esconderSeSumiu = object : Runnable {
        override fun run() {
            if (balao == null) return
            if (System.currentTimeMillis() - ultimaVistaEm >= TEMPO_APOS_SUMIR) esconder()
            else handler.postDelayed(this, 1000)
        }
    }

    override fun onServiceConnected() {
        instance = this
        store = Store(this)
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
    }

    override fun onDestroy() {
        esconder()
        instance = null
        super.onDestroy()
    }

    override fun onInterrupt() {}

    override fun onAccessibilityEvent(e: AccessibilityEvent?) {
        e ?: return
        val pkg = e.packageName?.toString() ?: return
        if (pkg !in PACOTES) return

        if (e.eventType == AccessibilityEvent.TYPE_VIEW_CLICKED) {
            verificarClique(e)
            return
        }
        // Junta vários eventos seguidos numa única leitura.
        handler.removeCallbacks(varrer)
        handler.postDelayed(varrer, 250)
    }

    // ------------------------------------------------------------ leitura

    private fun coletarTextos(): List<String> {
        val textos = mutableListOf<String>()
        val raizes = mutableListOf<AccessibilityNodeInfo>()
        try {
            windows?.forEach { w -> w.root?.let { if (it.packageName?.toString() in PACOTES) raizes += it } }
        } catch (_: Exception) { }
        if (raizes.isEmpty()) rootInActiveWindow?.let { if (it.packageName?.toString() in PACOTES) raizes += it }
        raizes.forEach { coletar(it, textos, 0) }
        return textos
    }

    private fun coletar(n: AccessibilityNodeInfo?, out: MutableList<String>, prof: Int) {
        if (n == null || prof > 40) return
        n.text?.toString()?.takeIf { it.isNotBlank() }?.let { out += it }
        n.contentDescription?.toString()?.takeIf { it.isNotBlank() && it != n.text?.toString() }?.let { out += it }
        for (i in 0 until n.childCount) coletar(n.getChild(i), out, prof + 1)
    }

    private fun varrerTela() {
        val textos = coletarTextos()
        val oferta = OfferParser.parse(textos)
        // Guarda só telas com cara de oferta (valor + km), para a tela inicial não apagar o registro.
        if (store.diagnosticoAtivo && (oferta != null ||
                (textos.any { it.contains("R$") } && textos.any { Regex("""\d\s*km""").containsMatchIn(it) }))) {
            store.ultimosTextos = textos.joinToString("\n")
        }
        oferta ?: return
        ultimaVistaEm = System.currentTimeMillis()
        if (oferta.assinatura == analiseAtual?.offer?.assinatura && balao != null) return
        mostrar(Calculator.analisar(oferta, store.settings()))
    }

    /** Registra sozinho quando o motorista toca em "Aceitar" na Uber. */
    private fun verificarClique(e: AccessibilityEvent) {
        val a = analiseAtual ?: return
        val textos = e.text.map { it.toString() }.toMutableList()
        coletar(e.source, textos, 0)
        if (textos.any { it.trim().equals("Aceitar", ignoreCase = true) }) registrar(a, automatico = true)
    }

    private fun registrar(a: Analise, automatico: Boolean) {
        if (!registradas.add(a.offer.assinatura)) {
            if (!automatico) Toast.makeText(this, "Essa corrida já foi contada", Toast.LENGTH_SHORT).show()
            return
        }
        store.registrar(a)
        if (balao != null) mostrar(a) // atualiza a linha "Hoje"
        Toast.makeText(this, "Corrida contada: ${Calculator.fmt(a.offer.valor)}", Toast.LENGTH_SHORT).show()
    }

    // ------------------------------------------------------------ balão

    fun mostrarTeste() {
        val o = Offer(26.94, 5, 0.9, 21, 8.2, "UberX", 4.75, 2.96, 0, true)
        ultimaVistaEm = System.currentTimeMillis()
        mostrar(Calculator.analisar(o, store.settings()))
    }

    private fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    private fun texto(t: String, sp: Float, negrito: Boolean = false, alpha: Float = 1f) = TextView(this).apply {
        text = t
        setTextColor(Color.WHITE)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
        if (negrito) setTypeface(typeface, android.graphics.Typeface.BOLD)
        this.alpha = alpha
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun mostrar(a: Analise) {
        analiseAtual = a
        val s = store.settings()
        val hoje = store.registrosHoje()
        val fatHoje = hoje.sumOf { it.valor }
        val o = a.offer

        val (cor, titulo) = when (a.veredito) {
            Veredito.ACEITAR -> Color.parseColor("#1B873F") to "✅ ACEITAR"
            Veredito.AVALIAR -> Color.parseColor("#B8740A") to "⚠️ AVALIAR"
            Veredito.RECUSAR -> Color.parseColor("#C62828") to "❌ RECUSAR"
        }

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(10), dp(14), dp(10))
            background = GradientDrawable().apply { setColor(cor); cornerRadius = dp(16).toFloat() }
            elevation = dp(8).toFloat()
        }

        // Linha 1: veredito + fechar
        val topo = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        topo.addView(texto(titulo, 22f, true), LinearLayout.LayoutParams(0, -2, 1f))
        topo.addView(texto("Lucro ${Calculator.fmt(a.lucro)}", 18f, true))
        topo.addView(texto("   ✕", 20f, true).apply { setOnClickListener { esconder() } })
        card.addView(topo)

        card.addView(texto(
            "${Calculator.fmt(a.rsKm)}/km  •  ${Calculator.fmt(a.lucroHora)}/h líquido", 16f, true))
        card.addView(texto(
            "${Calculator.km1(o.kmTotal)} km  •  ${o.minTotal} min  •  custo ${Calculator.fmt(a.custo)}" +
                (o.dinamico?.let { "  •  dinâmico +${Calculator.fmt(it)}" } ?: ""), 13f, alpha = 0.9f))
        card.addView(texto(
            "Busca ${Calculator.km1(o.buscaKm)} km/${o.buscaMin} min  •  Viagem ${Calculator.km1(o.viagemKm)} km/${o.viagemMin} min",
            13f, alpha = 0.9f))
        if (a.motivos.isNotEmpty()) card.addView(texto("• " + a.motivos.joinToString("\n• "), 13f, alpha = 0.95f))

        // Rodapé: meta do dia + botão
        val rodape = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(6), 0, 0)
        }
        val pct = if (s.metaDia > 0) (fatHoje / s.metaDia * 100).toInt() else 0
        rodape.addView(texto("Hoje: ${Calculator.fmt(fatHoje)} de ${Calculator.fmt(s.metaDia)} ($pct%)", 13f, alpha = 0.9f),
            LinearLayout.LayoutParams(0, -2, 1f))
        val jaContada = o.assinatura in registradas
        rodape.addView(Button(this).apply {
            text = if (jaContada) "Contada ✓" else "Aceitei"
            isAllCaps = false
            setTextColor(cor)
            background = GradientDrawable().apply { setColor(Color.WHITE); cornerRadius = dp(10).toFloat() }
            setPadding(dp(14), 0, dp(14), 0)
            minHeight = dp(36); minimumHeight = dp(36)
            setOnClickListener { registrar(a, automatico = false) }
        }, LinearLayout.LayoutParams(-2, dp(36)))
        card.addView(rodape)

        // Arrastar o balão para cima/baixo
        var yInicial = 0; var toqueInicial = 0f
        card.setOnTouchListener { v, ev ->
            val p = params ?: return@setOnTouchListener false
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> { yInicial = p.y; toqueInicial = ev.rawY; true }
                MotionEvent.ACTION_MOVE -> {
                    p.y = (yInicial + (ev.rawY - toqueInicial)).toInt().coerceAtLeast(0)
                    try { wm.updateViewLayout(v, p) } catch (_: Exception) { }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    getSharedPreferences("corridas", MODE_PRIVATE).edit().putInt("balaoY", p.y).apply(); true
                }
                else -> false
            }
        }

        esconder(manterAnalise = true)
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP
            horizontalMargin = 0.03f
            y = getSharedPreferences("corridas", MODE_PRIVATE).getInt("balaoY", dp(70))
        }
        try {
            wm.addView(card, lp)
            balao = card; params = lp
            handler.removeCallbacks(esconderSeSumiu)
            handler.postDelayed(esconderSeSumiu, 1000)
        } catch (ex: Exception) {
            Toast.makeText(this, "Não consegui mostrar o balão: ${ex.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun esconder(manterAnalise: Boolean = false) {
        balao?.let { try { wm.removeView(it) } catch (_: Exception) { } }
        balao = null
        if (!manterAnalise) analiseAtual = null
    }
}
