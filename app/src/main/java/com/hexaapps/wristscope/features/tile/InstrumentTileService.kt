package com.hexaapps.wristscope.features.tile

import android.content.Context
import androidx.concurrent.futures.CallbackToFutureAdapter
import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.ColorBuilders.argb
import androidx.wear.protolayout.DimensionBuilders.dp
import androidx.wear.protolayout.DimensionBuilders.expand
import androidx.wear.protolayout.DimensionBuilders.sp
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.LayoutElementBuilders.Column
import androidx.wear.protolayout.LayoutElementBuilders.LayoutElement
import androidx.wear.protolayout.LayoutElementBuilders.Row
import androidx.wear.protolayout.LayoutElementBuilders.Spacer
import androidx.wear.protolayout.LayoutElementBuilders.Text
import androidx.wear.protolayout.ModifiersBuilders
import androidx.wear.protolayout.ResourceBuilders
import androidx.wear.protolayout.TimelineBuilders
import androidx.wear.tiles.RequestBuilders
import androidx.wear.tiles.TileBuilders
import androidx.wear.tiles.TileService
import com.google.common.util.concurrent.ListenableFuture
import com.hexaapps.wristscope.MainActivity
import com.hexaapps.wristscope.WristScopeApp
import com.hexaapps.wristscope.core.utilities.Format
import com.hexaapps.wristscope.domain.models.AppSettings
import com.hexaapps.wristscope.domain.models.InstrumentType
import com.hexaapps.wristscope.domain.models.MeasurementSession
import com.hexaapps.wristscope.domain.models.SessionPhase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** Shortcut tile showing stored results. It never touches a sensor. */
class InstrumentTileService : TileService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onTileRequest(requestParams: RequestBuilders.TileRequest): ListenableFuture<TileBuilders.Tile> =
        CallbackToFutureAdapter.getFuture { completer ->
            scope.launch {
                try {
                    completer.set(buildTile())
                } catch (e: Exception) {
                    completer.setException(e)
                }
            }
            "wristscope-tile"
        }

    override fun onTileResourcesRequest(
        requestParams: RequestBuilders.ResourcesRequest,
    ): ListenableFuture<ResourceBuilders.Resources> = CallbackToFutureAdapter.getFuture { completer ->
        completer.set(ResourceBuilders.Resources.Builder().setVersion(RESOURCES_VERSION).build())
        "wristscope-tile-resources"
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private suspend fun buildTile(): TileBuilders.Tile {
        val container = (application as WristScopeApp).container
        val settings = container.settings.current()
        val column = Column.Builder().setWidth(expand())
            .addContent(text("WRISTSCOPE", 12f, MUTED))
            .addContent(Spacer.Builder().setHeight(dp(6f)).build())
        InstrumentType.entries.forEach { type ->
            val active = container.monitor(type).state.value.phase != SessionPhase.IDLE
            column.addContent(row(type, container.sessions.latest(type), active, settings))
            column.addContent(Spacer.Builder().setHeight(dp(4f)).build())
        }
        return TileBuilders.Tile.Builder()
            .setResourcesVersion(RESOURCES_VERSION)
            .setTileTimeline(TimelineBuilders.Timeline.fromLayoutElement(column.build()))
            .build()
    }

    private fun row(type: InstrumentType, last: MeasurementSession?, active: Boolean, settings: AppSettings): LayoutElement {
        val value = when {
            active -> "Session active"
            last == null -> "No sessions yet"
            else -> Format.headline(last, settings.speedUnit, settings.accelerationUnit)
        }
        val launch = ActionBuilders.LaunchAction.Builder().setAndroidActivity(
            ActionBuilders.AndroidActivity.Builder()
                .setPackageName(packageName)
                .setClassName(MainActivity::class.java.name)
                .addKeyToExtraMapping(MainActivity.EXTRA_INSTRUMENT, ActionBuilders.stringExtra(type.name))
                .build(),
        ).build()
        val modifiers = ModifiersBuilders.Modifiers.Builder()
            .setClickable(ModifiersBuilders.Clickable.Builder().setId(type.name).setOnClick(launch).build())
            .setSemantics(
                ModifiersBuilders.Semantics.Builder().setContentDescription("Open ${Format.title(type)}. $value").build(),
            )
            .setBackground(
                ModifiersBuilders.Background.Builder().setColor(argb(SURFACE))
                    .setCorner(ModifiersBuilders.Corner.Builder().setRadius(dp(24f)).build()).build(),
            )
            .build()
        val content = Column.Builder()
            .addContent(text(Format.title(type), 13f, WHITE))
            .addContent(text(value, 11f, if (active) ACCENT else MUTED))
            .build()
        return Row.Builder().setWidth(dp(150f)).setHeight(dp(48f))
            .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
            .setModifiers(modifiers)
            .addContent(LayoutElementBuilders.Box.Builder().setWidth(expand()).addContent(content).build())
            .build()
    }

    private fun text(value: String, size: Float, color: Int): LayoutElement = Text.Builder().setText(value)
        .setFontStyle(LayoutElementBuilders.FontStyle.Builder().setSize(sp(size)).setColor(argb(color)).build())
        .build()

    companion object {
        private const val RESOURCES_VERSION = "1"
        private const val WHITE = 0xFFFFFFFF.toInt()
        private const val MUTED = 0xFF9AA5B1.toInt()
        private const val ACCENT = 0xFF00E5FF.toInt()
        private const val SURFACE = 0xFF15191E.toInt()

        fun requestUpdate(context: Context) =
            getUpdater(context).requestUpdate(InstrumentTileService::class.java)
    }
}
