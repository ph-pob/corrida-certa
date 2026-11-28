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
        if (!store.ligado) return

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
        if (!store.ligado) { esconder(); return }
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

    /** Chamado quando o motorista liga/desliga pelo app ou pelo atalho. */
    fun aplicarLigado() {
        if (!store.ligado) { handler.removeCallbacks(varrer); esconder() }
    }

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

        val (cor, icone, titulo) = when (a.veredito) {
            Veredito.ACEITAR -> Triple(Color.parseColor("#22C55E"), "✓", "ACEITAR")
            Veredito.AVALIAR -> Triple(Color.parseColor("#F59E0B"), "!", "AVALIAR")
            Veredito.RECUSAR -> Triple(Color.parseColor("#EF4444"), "✕", "RECUSAR")
        }
        val cinza = Color.parseColor("#9CA3AF")

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(14), dp(18), dp(14))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#F2121417"))
                cornerRadius = dp(24).toFloat()
                setStroke(dp(3), cor)
            }
            elevation = dp(10).toFloat()
        }

        // Topo: ícone redondo + veredito + fechar
        val topo = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        topo.addView(texto(icone, 22f, true).apply {
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#121417"))
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(cor) }
        }, LinearLayout.LayoutParams(dp(40), dp(40)))
        topo.addView(texto(titulo, 28f, true).apply {
            setTextColor(cor); setPadding(dp(12), 0, 0, 0); letterSpacing = 0.04f
        }, LinearLayout.LayoutParams(0, -2, 1f))
        topo.addView(texto("✕", 22f).apply {
            setTextColor(cinza); gravity = Gravity.CENTER
            setOnClickListener { esconder() }
        }, LinearLayout.LayoutParams(dp(44), dp(44)))
        card.addView(topo)

        // Três números grandes
        fun metrica(valor: String, rotulo: String) = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            addView(texto(valor, 26f, true).apply { gravity = Gravity.CENTER; maxLines = 1 })
            addView(texto(rotulo, 13f).apply { setTextColor(cinza); gravity = Gravity.CENTER })
        }
        val numeros = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(12), 0, dp(10))
            addView(metrica(Calculator.fmt0(a.lucro), "lucro"), LinearLayout.LayoutParams(0, -2, 1f))
            addView(metrica(Calculator.fmt(a.rsKm).replace("R$ ", "R$"), "por km"), LinearLayout.LayoutParams(0, -2, 1f))
            addView(metrica(Calculator.fmt0(a.lucroHora), "lucro/hora"), LinearLayout.LayoutParams(0, -2, 1f))
        }
        card.addView(numeros)

        // Linha de baixo: km/min + motivo + botão
        val rodape = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val resumo = "${Calculator.km1(o.kmTotal)} km • ${o.minTotal} min" +
            (a.motivos.firstOrNull()?.let { "\n$it" } ?: "")
        rodape.addView(texto(resumo, 16f).apply { setTextColor(Color.parseColor("#E5E7EB")) },
            LinearLayout.LayoutParams(0, -2, 1f))
        val jaContada = o.assinatura in registradas
        rodape.addView(Button(this).apply {
            text = if (jaContada) "Contada ✓" else "Aceitei"
            isAllCaps = false
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTextColor(Color.parseColor("#121417"))
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            background = GradientDrawable().apply { setColor(cor); cornerRadius = dp(14).toFloat() }
            setPadding(dp(16), 0, dp(16), 0)
            minHeight = dp(44); minimumHeight = dp(44); stateListAnimator = null
            setOnClickListener { registrar(a, automatico = false) }
        }, LinearLayout.LayoutParams(-2, dp(44)))
        card.addView(rodape)

        // Barra fina da meta do dia
        if (s.metaDia > 0) {
            val frac = (fatHoje / s.metaDia).coerceIn(0.0, 1.0).toFloat()
            val barra = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                background = GradientDrawable().apply { setColor(Color.parseColor("#33FFFFFF")); cornerRadius = dp(3).toFloat() }
                addView(View(this@CorridaService).apply {
                    background = GradientDrawable().apply { setColor(cor); cornerRadius = dp(3).toFloat() }
                }, LinearLayout.LayoutParams(0, -1, frac))
                addView(View(this@CorridaService), LinearLayout.LayoutParams(0, -1, 1f - frac))
            }
            card.addView(barra, LinearLayout.LayoutParams(-1, dp(5)).apply { topMargin = dp(12) })
            card.addView(texto("Meta: ${Calculator.fmt0(fatHoje)} de ${Calculator.fmt0(s.metaDia)}", 12f).apply {
                setTextColor(cinza); setPadding(0, dp(4), 0, 0)
            })
        }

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
