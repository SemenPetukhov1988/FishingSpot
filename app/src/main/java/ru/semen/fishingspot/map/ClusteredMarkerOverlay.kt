package ru.semen.fishingspot.map

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Point
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.view.MotionEvent
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Overlay
import ru.semen.fishingspot.map.point.data.FishingSpot
import kotlin.math.abs

class ClusteredMarkerOverlay(
    private val context: Context,
    private val spots: List<FishingSpot>,
    private val singleIcon: Drawable?,
    private val onSingleClick: (FishingSpot) -> Unit,
    private val onClusterClick: (List<FishingSpot>) -> Unit
) : Overlay() {

    private val clusterRadiusPx = 40f

    private val clusterTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 32f
        typeface = Typeface.DEFAULT_BOLD
        textAlign = Paint.Align.CENTER
    }

    private val namePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK
        textSize = 28f
        typeface = Typeface.DEFAULT_BOLD
        textAlign = Paint.Align.CENTER
        setShadowLayer(3f, 0f, 0f, Color.WHITE)
    }

    private val circlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#0077FF")
        style = Paint.Style.FILL
    }

    // ✅ Кэш кластеров для мгновенной обработки кликов
    private var currentClusters: List<Cluster> = emptyList()

    data class Cluster(
        val center: Point,
        val spots: List<FishingSpot>
    )

    override fun draw(canvas: Canvas, mapView: MapView, shadow: Boolean) {
        if (shadow) return

        // ✅ Обновляем кэш ТОЛЬКО при отрисовке
        currentClusters = buildClusters(mapView)

        currentClusters.forEach { cluster ->
            if (cluster.spots.size == 1) {
                val spot = cluster.spots.first()
                val point = GeoPoint(spot.latitude, spot.longitude)
                val screenPos = Point()
                mapView.projection.toPixels(point, screenPos)

                singleIcon?.let { drawable ->
                    val w = drawable.intrinsicWidth
                    val h = drawable.intrinsicHeight
                    drawable.setBounds(
                        screenPos.x - w / 2,
                        screenPos.y - h,
                        screenPos.x + w / 2,
                        screenPos.y
                    )
                    drawable.draw(canvas)
                }

                canvas.drawText(
                    spot.authorName.ifEmpty { "Неизвестно" },
                    screenPos.x.toFloat(),
                    screenPos.y + 20f,
                    namePaint
                )
            } else {
                val cx = cluster.center.x.toFloat()
                val cy = cluster.center.y.toFloat()
                val radius = 30f

                canvas.drawCircle(cx, cy, radius, circlePaint)
                val text = cluster.spots.size.toString()
                val textHeight = clusterTextPaint.descent() + clusterTextPaint.ascent()
                canvas.drawText(text, cx, cy - textHeight / 2, clusterTextPaint)
            }
        }
    }

    private fun buildClusters(mapView: MapView): List<Cluster> {
        val result = mutableListOf<Cluster>()
        val processed = mutableSetOf<String>()

        spots.forEach { spot ->
            if (spot.documentId in processed) return@forEach

            val point = GeoPoint(spot.latitude, spot.longitude)
            val screenPos = Point()
            mapView.projection.toPixels(point, screenPos)

            val nearby = spots.filter { other ->
                if (other.documentId in processed) return@filter false
                val otherPoint = GeoPoint(other.latitude, other.longitude)
                val otherScreen = Point()
                mapView.projection.toPixels(otherPoint, otherScreen)
                val dx = abs(screenPos.x - otherScreen.x)
                val dy = abs(screenPos.y - otherScreen.y)
                dx < clusterRadiusPx && dy < clusterRadiusPx
            }

            if (nearby.isNotEmpty()) {
                nearby.forEach { processed.add(it.documentId) }
                result.add(Cluster(screenPos, nearby))
            }
        }
        return result
    }

    override fun onSingleTapConfirmed(e: MotionEvent?, mapView: MapView): Boolean {
        val tapX = e?.x ?: return false
        val tapY = e?.y ?: return false

        // ✅ Просто читаем кэш, никаких пересчётов — клик сработает мгновенно!
        currentClusters.forEach { cluster ->
            val dx = abs(tapX - cluster.center.x)
            val dy = abs(tapY - cluster.center.y)

            if (dx < 50 && dy < 60) {
                if (cluster.spots.size == 1) {
                    onSingleClick(cluster.spots.first())
                } else {
                    onClusterClick(cluster.spots)
                }
                return true
            }
        }
        return false
    }
}