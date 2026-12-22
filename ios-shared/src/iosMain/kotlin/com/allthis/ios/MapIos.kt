package com.allthis.ios.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.viewinterop.UIKitView
import com.allthis.ios.data.LatLon
import com.allthis.ios.data.MapFrame
import com.allthis.ios.data.MapPin
import com.allthis.ios.data.PinTone
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCAction
import kotlinx.cinterop.ObjCSignatureOverride
import kotlinx.cinterop.cValue
import kotlinx.cinterop.useContents
import platform.CoreLocation.CLLocationCoordinate2D
import platform.Foundation.NSSelectorFromString
import platform.MapKit.MKAnnotationProtocol
import platform.MapKit.MKAnnotationView
import platform.MapKit.MKCircle
import platform.MapKit.MKCircleRenderer
import platform.MapKit.MKCoordinateRegion
import platform.MapKit.MKMapView
import platform.MapKit.MKMapViewDelegateProtocol
import platform.MapKit.MKMarkerAnnotationView
import platform.MapKit.MKOverlayProtocol
import platform.MapKit.MKOverlayRenderer
import platform.MapKit.MKPointAnnotation
import platform.MapKit.addOverlay
import platform.MapKit.overlays
import platform.MapKit.removeOverlays
import platform.UIKit.UIColor
import platform.UIKit.UIGestureRecognizerStateBegan
import platform.UIKit.UILongPressGestureRecognizer
import platform.darwin.NSObject

/** Pin de AllThis dentro de MapKit: recuerda su id, su color y el texto del globo (línea del vehículo). */
private class PinAnnotation(val pinId: String, val tone: PinTone, val glyph: String? = null) : MKPointAnnotation()

/** Texto dentro del globo: un punto en los que solo marcan una posición, la línea (3 letras como mucho) en los vehículos. */
private fun glyphOf(p: MapPin): String? = when {
    isMarkerOnly(p.tone) -> "•"
    p.tone == PinTone.VEHICLE -> p.label.takeIf { it.isNotBlank() && it.length <= 3 }
    else -> null
}

/** Id del pin de [AllThisMap]'s `me` dentro de [MapHolder.annotations]: no choca con ningún id de pin. */
private const val ME_KEY = "\u0000yo"

private fun Color.ui(alpha: Float = this.alpha): UIColor =
    UIColor.colorWithRed(red.toDouble(), green.toDouble(), blue.toDouble(), alpha.toDouble())

@OptIn(ExperimentalForeignApi::class)
private fun coord(p: LatLon) = cValue<CLLocationCoordinate2D> { this.latitude = p.lat; this.longitude = p.lon }

/** Delegado del mapa: dibuja pines y círculos y avisa del pin tocado. Clase con instancia retenida (MKMapView.delegate es débil). */
@OptIn(ExperimentalForeignApi::class)
private class MapDelegate : NSObject(), MKMapViewDelegateProtocol {
    var onTap: (String) -> Unit = {}
    var onMoved: ((LatLon) -> Unit)? = null
    /** Color de cada círculo (el del lugar, el del radio de búsqueda…). Se compara por identidad. */
    val circleTones = mutableListOf<Pair<MKCircle, PinTone>>()

    /** mapView(_:regionDidChangeAnimated:) (iOS 3+): el mapa terminó de moverse; se pasa su centro. */
    @ObjCSignatureOverride
    override fun mapView(mapView: MKMapView, regionDidChangeAnimated: Boolean) {
        val moved = onMoved ?: return
        moved(mapView.centerCoordinate.useContents { LatLon(latitude, longitude) })
    }

    @ObjCSignatureOverride
    override fun mapView(mapView: MKMapView, viewForAnnotation: MKAnnotationProtocol): MKAnnotationView? {
        val a = viewForAnnotation as? PinAnnotation ?: return null
        val v = (mapView.dequeueReusableAnnotationViewWithIdentifier("pin") as? MKMarkerAnnotationView)
            ?: MKMarkerAnnotationView(annotation = a, reuseIdentifier = "pin")
        v.annotation = a
        v.markerTintColor = pinColor(a.tone).ui()
        v.glyphText = a.glyph
        v.displayPriority = 1000f // siempre visibles: son pocos y el precio importa
        v.canShowCallout = false
        return v
    }

    @ObjCSignatureOverride
    override fun mapView(mapView: MKMapView, didSelectAnnotationView: MKAnnotationView) {
        val a = didSelectAnnotationView.annotation as? PinAnnotation ?: return
        if (isMarkerOnly(a.tone)) { mapView.deselectAnnotation(a, false); return }
        onTap(a.pinId)
    }

    @ObjCSignatureOverride
    override fun mapView(mapView: MKMapView, rendererForOverlay: MKOverlayProtocol): MKOverlayRenderer {
        val c = rendererForOverlay as? MKCircle ?: return MKOverlayRenderer(overlay = rendererForOverlay)
        val tone = circleTones.firstOrNull { it.first === c }?.second ?: PinTone.PLACE
        return MKCircleRenderer(circle = c).apply {
            val color = pinColor(tone)
            fillColor = color.ui(if (tone == PinTone.PICK) 0.08f else 0.18f)
            strokeColor = color.ui()
            lineWidth = 2.0
        }
    }
}

/** Objetivo de la pulsación larga: convierte el punto tocado en coordenadas. Clase NSObject con instancia retenida. */
@OptIn(ExperimentalForeignApi::class)
private class PickTarget : NSObject() {
    var onPick: ((LatLon) -> Unit)? = null

    @ObjCAction
    fun onLongPress(sender: UILongPressGestureRecognizer) {
        if (sender.state != UIGestureRecognizerStateBegan) return
        val map = sender.view as? MKMapView ?: return
        val pick = onPick ?: return
        val c = map.convertPoint(sender.locationInView(map), toCoordinateFromView = map)
        val p = c.useContents { LatLon(this.latitude, this.longitude) }
        if (p.valid) pick(p)
    }
}

/** Lo que el mapa necesita conservar entre recomposiciones. */
private class MapHolder {
    val delegate = MapDelegate()
    val picker = PickTarget()
    var longPress: UILongPressGestureRecognizer? = null
    var pins: List<MapPin>? = null
    var me: LatLon? = null
    /** Círculos dibujados (id, centro, radio): solo se rehacen si cambian. */
    var circles: List<Triple<String, LatLon, Int>>? = null
    var frame: MapFrame? = null
    val annotations = mutableMapOf<String, PinAnnotation>()
}

@OptIn(ExperimentalForeignApi::class)
@Composable
actual fun AllThisMap(pins: List<MapPin>, frame: MapFrame?, selected: String?, onPinTap: (String) -> Unit, modifier: Modifier, me: LatLon?, onPick: ((LatLon) -> Unit)?, onMoved: ((LatLon) -> Unit)?) {
    val holder = remember { MapHolder() }
    val tap = rememberUpdatedState(onPinTap)
    val pick = rememberUpdatedState(onPick)
    holder.delegate.onTap = { tap.value(it) }
    holder.picker.onPick = if (onPick != null) { p -> pick.value?.invoke(p) } else null
    val moved = rememberUpdatedState(onMoved)
    holder.delegate.onMoved = if (onMoved != null) { p -> moved.value?.invoke(p) } else null
    UIKitView(
        factory = {
            MKMapView().apply {
                delegate = holder.delegate
                showsCompass = true
                showsScale = true
                pitchEnabled = false
                val lp = UILongPressGestureRecognizer(target = holder.picker, action = NSSelectorFromString("onLongPress:"))
                lp.minimumPressDuration = 0.5
                addGestureRecognizer(lp)
                holder.longPress = lp
            }
        },
        modifier = modifier,
        update = { map ->
            holder.longPress?.enabled = onPick != null
            if (holder.pins != pins || holder.me != me) {
                holder.pins = pins; holder.me = me
                // Se actualiza por id (antes se quitaba y ponía todo): un vehículo con el mismo id se desplaza a su nueva posición
                // (MKAnnotation.coordinate es observable, iOS 4+) sin parpadeo ni perder la selección. Cambiar color o globo lo rehace.
                val want = LinkedHashMap<String, MapPin>()
                pins.forEach { want[it.id] = it }
                me?.let { want[ME_KEY] = MapPin(ME_KEY, it, "Tú", tone = PinTone.ME) }
                holder.annotations.entries.toList().forEach { (id, a) ->
                    val p = want[id]
                    if (p == null || p.tone != a.tone || glyphOf(p) != a.glyph) { map.removeAnnotation(a); holder.annotations.remove(id) }
                }
                want.values.forEach { p ->
                    val a = holder.annotations[p.id] ?: PinAnnotation(p.id.takeIf { it != ME_KEY }.orEmpty(), p.tone, glyphOf(p))
                    a.setCoordinate(coord(p.position))
                    // El título se lee bajo el pin: en las gasolineras, el precio; en la recarga, la potencia.
                    a.setTitle(if (p.tone == PinTone.VEHICLE) p.title else p.label.ifBlank { p.title })
                    a.setSubtitle(if (p.tone != PinTone.VEHICLE && p.label.isNotBlank()) p.title else null)
                    if (holder.annotations[p.id] == null) { holder.annotations[p.id] = a; map.addAnnotation(a) }
                }
                val circles = pins.mapNotNull { p -> p.radiusMeters?.let { Triple(p.id, p.position, it) } }
                if (circles != holder.circles) {
                    holder.circles = circles
                    map.removeOverlays(map.overlays)
                    holder.delegate.circleTones.clear()
                    pins.forEach { p ->
                        p.radiusMeters?.let { r ->
                            val c = MKCircle.circleWithCenterCoordinate(coord(p.position), r.toDouble())
                            holder.delegate.circleTones += c to p.tone
                            map.addOverlay(c)
                        }
                    }
                }
            }
            if (frame != null && frame != holder.frame) {
                val first = holder.frame == null
                holder.frame = frame
                val region = cValue<MKCoordinateRegion> {
                    this.center.latitude = frame.center.lat; this.center.longitude = frame.center.lon
                    this.span.latitudeDelta = frame.latSpan; this.span.longitudeDelta = frame.lonSpan
                }
                map.setRegion(map.regionThatFits(region), animated = !first)
            }
            val want = selected?.takeIf { it != ME_KEY }?.let { holder.annotations[it] }
            map.selectedAnnotations.filterIsInstance<PinAnnotation>().filter { it !== want }.forEach { map.deselectAnnotation(it, false) }
            if (want != null && map.selectedAnnotations.none { it === want }) map.selectAnnotation(want, true)
        },
        onRelease = { map ->
            holder.longPress?.let { map.removeGestureRecognizer(it) }
            holder.longPress = null
            map.delegate = null
        },
    )
}
