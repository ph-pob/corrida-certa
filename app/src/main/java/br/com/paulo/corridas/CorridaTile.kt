package br.com.paulo.corridas

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast

/** Atalho na barra de notificações para ligar/desligar o leitor. */
class CorridaTile : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        atualizar()
    }

    override fun onClick() {
        super.onClick()
        val store = Store(this)
        store.ligado = !store.ligado
        CorridaService.instance?.aplicarLigado()
        atualizar()
        if (CorridaService.instance == null && store.ligado) {
            Toast.makeText(this, "Ative o Corrida Certa em Acessibilidade", Toast.LENGTH_LONG).show()
        }
    }

    private fun atualizar() {
        val tile = qsTile ?: return
        val ligado = Store(this).ligado
        tile.state = if (ligado) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = "Corrida Certa"
        if (android.os.Build.VERSION.SDK_INT >= 29) tile.subtitle = if (ligado) "Ligado" else "Desligado"
        tile.updateTile()
    }
}
