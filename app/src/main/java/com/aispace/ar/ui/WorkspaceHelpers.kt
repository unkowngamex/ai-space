package com.aispace.ar.ui

import com.aispace.ar.ar.ArMath
import com.aispace.ar.ar.ArTrackingSnapshot
import com.aispace.ar.model.BrowserTab
import com.aispace.ar.model.PanelKind
import com.aispace.ar.model.PanelState
import com.aispace.ar.model.WorkspacePreset
import kotlin.math.max
import kotlin.math.min

object WorkspaceHelpers {

    fun panelWidthDp(viewportW: Float): Float =
        min(viewportW * 0.78f, 315f).coerceAtLeast(210f)

    fun clampPanel(panel: PanelState, widthDp: Float, heightDp: Float): PanelState {
        val w = if (panel.minimized) 205f else panelWidthDp(widthDp)
        val minH = if (panel.minimized) 52f else 140f
        val maxX = max(0f, widthDp - w)
        val maxY = max(0f, heightDp - minH)
        return panel.copy(
            xDp = panel.xDp.coerceIn(0f, maxX),
            yDp = panel.yDp.coerceIn(0f, maxY)
        )
    }

    fun defaultPanelsForWorkspace(
        roomId: String,
        workspaceId: String,
        preset: WorkspacePreset,
        widthDp: Float,
        heightDp: Float
    ): List<PanelState> {
        val pw = panelWidthDp(widthDp)
        val xLeft = (widthDp * 0.04f).coerceIn(8f, max(8f, widthDp - pw - 8f))
        val xRight = (widthDp * 0.96f - pw).coerceIn(8f, max(8f, widthDp - pw - 8f))
        val xMid = (widthDp * 0.08f).coerceIn(8f, max(8f, widthDp - pw - 8f))
        val yTop = (heightDp * 0.14f).coerceIn(72f, max(72f, heightDp - 240f))
        val yMid = (heightDp * 0.36f).coerceIn(72f, max(72f, heightDp - 240f))
        val yLow = (heightDp * 0.56f).coerceIn(72f, max(72f, heightDp - 240f))

        fun pid(suffix: String) = "${roomId}_${workspaceId}_$suffix"

        return when (preset) {
            WorkspacePreset.STUDY -> listOf(
                PanelState(
                    id = pid("assistant"), roomId = roomId, workspaceId = workspaceId,
                    kind = PanelKind.AI_ASSISTANT, isBuiltIn = true,
                    spatialX = -0.35f, spatialY = 0.12f, spatialZ = -1.45f,
                    xDp = xLeft, yDp = yTop, zIndex = 2f
                ),
                PanelState(
                    id = pid("notes"), roomId = roomId, workspaceId = workspaceId,
                    kind = PanelKind.NOTES, isBuiltIn = true,
                    spatialX = 0.35f, spatialY = 0.05f, spatialZ = -1.45f,
                    xDp = xRight, yDp = yMid, zIndex = 3f
                ),
                PanelState(
                    id = pid("timer"), roomId = roomId, workspaceId = workspaceId,
                    kind = PanelKind.TIMER, isBuiltIn = false,
                    spatialX = 0f, spatialY = -0.25f, spatialZ = -1.35f,
                    xDp = xMid, yDp = yLow, zIndex = 4f
                )
            )
            WorkspacePreset.CODING -> listOf(
                PanelState(
                    id = pid("browser"), roomId = roomId, workspaceId = workspaceId,
                    kind = PanelKind.BROWSER, isBuiltIn = true,
                    spatialX = -0.38f, spatialY = 0.1f, spatialZ = -1.50f,
                    xDp = xLeft, yDp = yTop, zIndex = 2f,
                    browserTabs = listOf(BrowserTab("tab-dev", "GitHub", "https://github.com/"))
                ),
                PanelState(
                    id = pid("tasks"), roomId = roomId, workspaceId = workspaceId,
                    kind = PanelKind.TASKS, isBuiltIn = true,
                    spatialX = 0.38f, spatialY = 0.05f, spatialZ = -1.45f,
                    xDp = xRight, yDp = yMid, zIndex = 3f
                ),
                PanelState(
                    id = pid("assistant"), roomId = roomId, workspaceId = workspaceId,
                    kind = PanelKind.AI_ASSISTANT, isBuiltIn = false,
                    spatialX = 0f, spatialY = -0.24f, spatialZ = -1.40f,
                    xDp = xMid, yDp = yLow, zIndex = 4f
                )
            )
            WorkspacePreset.ENTERTAINMENT -> listOf(
                PanelState(
                    id = pid("browser"), roomId = roomId, workspaceId = workspaceId,
                    kind = PanelKind.BROWSER, isBuiltIn = true,
                    spatialX = 0f, spatialY = 0.10f, spatialZ = -1.55f,
                    xDp = xLeft, yDp = yTop, zIndex = 2f,
                    browserTabs = listOf(BrowserTab("tab-yt", "YouTube", "https://m.youtube.com/"))
                ),
                PanelState(
                    id = pid("launcher"), roomId = roomId, workspaceId = workspaceId,
                    kind = PanelKind.APP_LAUNCHER, isBuiltIn = false,
                    spatialX = 0.35f, spatialY = -0.22f, spatialZ = -1.40f,
                    xDp = xRight, yDp = yLow, zIndex = 3f
                )
            )
            else -> listOf(
                PanelState(
                    id = pid("assistant"), roomId = roomId, workspaceId = workspaceId,
                    kind = PanelKind.AI_ASSISTANT, isBuiltIn = true,
                    spatialX = -0.36f, spatialY = 0.14f, spatialZ = -1.48f,
                    xDp = xLeft, yDp = yTop, zIndex = 2f
                ),
                PanelState(
                    id = pid("chatgpt"), roomId = roomId, workspaceId = workspaceId,
                    kind = PanelKind.CHATGPT, isBuiltIn = true,
                    spatialX = 0.36f, spatialY = 0.04f, spatialZ = -1.48f,
                    xDp = xRight, yDp = yMid, zIndex = 3f
                ),
                PanelState(
                    id = pid("notes"), roomId = roomId, workspaceId = workspaceId,
                    kind = PanelKind.NOTES, isBuiltIn = true,
                    spatialX = 0f, spatialY = -0.26f, spatialZ = -1.38f,
                    xDp = xMid, yDp = yLow, zIndex = 4f
                )
            )
        }
    }

    fun projectPanel(
        panel: PanelState,
        snapshot: ArTrackingSnapshot,
        usingArCore: Boolean,
        viewportWPx: Int,
        viewportHPx: Int,
        occluded: Boolean
    ): PanelProjection {
        if (!usingArCore || !panel.hasSpatialPlacement || snapshot.roomOriginPose == null) {
            return PanelProjection(
                visible = true,
                screenX = null,
                screenY = null,
                perspectiveScale = 1f,
                relativeYawDeg = 0f,
                occluded = false
            )
        }

        val worldMat = ArMath.roomLocalToWorldMatrix(
            roomOriginPose = snapshot.roomOriginPose,
            localX = panel.spatialX,
            localY = panel.spatialY,
            localZ = panel.spatialZ,
            yawDeg = panel.rotYawDeg,
            pitchDeg = panel.rotPitchDeg,
            rollDeg = panel.rotRollDeg
        )
        val worldPt = floatArrayOf(worldMat[12], worldMat[13], worldMat[14], 1f)
        val proj = ArMath.projectWorldPointToScreen(
            worldPoint = worldPt,
            viewMatrix = snapshot.viewMatrix,
            projectionMatrix = snapshot.projectionMatrix,
            viewportWidthPx = viewportWPx,
            viewportHeightPx = viewportHPx,
            panelYawDeg = panel.rotYawDeg,
            cameraYawDeg = snapshot.cameraYawDeg
        )
        return PanelProjection(
            visible = proj.visible,
            screenX = proj.screenX,
            screenY = proj.screenY,
            perspectiveScale = proj.perspectiveScale,
            relativeYawDeg = proj.relativeYawDeg,
            occluded = occluded
        )
    }
}
