package com.aispace.ar.gesture

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import java.util.concurrent.ConcurrentHashMap

data class PanelBounds(
    val id: String,
    val rect: Rect,
    val zIndex: Float
)

data class HitTarget(
    val id: String,
    val rect: Rect,
    val layerPriority: Float,
    val onTap: () -> Unit
)

class HitTargetRegistry {
    private val panels = ConcurrentHashMap<String, PanelBounds>()
    private val targets = ConcurrentHashMap<String, HitTarget>()

    fun registerPanel(id: String, rect: Rect, zIndex: Float) {
        panels[id] = PanelBounds(id, rect, zIndex)
    }

    fun unregisterPanel(id: String) {
        panels.remove(id)
    }

    fun registerTarget(id: String, rect: Rect, layerPriority: Float, onTap: () -> Unit) {
        targets[id] = HitTarget(id, rect, layerPriority, onTap)
    }

    fun unregisterTarget(id: String) {
        targets.remove(id)
    }

    fun hitPanelAt(point: Offset): String? {
        return panels.values
            .filter { it.rect.contains(point) }
            .maxByOrNull { it.zIndex }
            ?.id
    }

    fun hitTargetAt(point: Offset): HitTarget? {
        return targets.values
            .filter { it.rect.contains(point) }
            .maxByOrNull { it.layerPriority }
    }

    fun clear() {
        panels.clear()
        targets.clear()
    }
}
