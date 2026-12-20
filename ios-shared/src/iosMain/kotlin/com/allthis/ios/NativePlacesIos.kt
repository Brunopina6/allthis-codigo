@file:OptIn(ExperimentalForeignApi::class)

package com.allthis.ios.data

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.useContents
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import platform.CoreLocation.CLLocationCoordinate2DMake
import platform.Foundation.NSError
import platform.MapKit.*

/**
 * `MKLocalSearch` (iOS 6.1) con `MKLocalPointsOfInterestRequest` (iOS 14): una petición por tipo, para que unos no tapen a otros.
 * Si el radio pasa del máximo de Apple, se busca por texto en la región. Categorías de iOS 13; las de monumentos son de iOS 18 y
 * AllThis funciona desde iOS 17, así que los lugares de interés se completan con una búsqueda por texto.
 */
actual object NativePlaces {
    actual val available = true

    private fun categories(k: NearbyKind): List<String?> = when (k) {
        NearbyKind.RESTAURANT -> listOf(MKPointOfInterestCategoryRestaurant)
        NearbyKind.BAR -> listOf(MKPointOfInterestCategoryCafe, MKPointOfInterestCategoryNightlife, MKPointOfInterestCategoryBrewery, MKPointOfInterestCategoryWinery)
        NearbyKind.HOTEL -> listOf(MKPointOfInterestCategoryHotel)
        NearbyKind.SIGHT -> listOf(MKPointOfInterestCategoryMuseum)
        NearbyKind.ATM -> listOf(MKPointOfInterestCategoryATM)
        NearbyKind.PHARMACY -> listOf(MKPointOfInterestCategoryPharmacy)
        NearbyKind.PARKING -> listOf(MKPointOfInterestCategoryParking)
        NearbyKind.SUPERMARKET -> listOf(MKPointOfInterestCategoryFoodMarket)
        NearbyKind.TOILETS -> listOf(MKPointOfInterestCategoryRestroom)
        NearbyKind.CINEMA -> listOf(MKPointOfInterestCategoryMovieTheater)
    }

    private fun byCategory(c: LatLon, radiusM: Int, k: NearbyKind): MKLocalSearch {
        val filter = MKPointOfInterestFilter(includingCategories = categories(k).filterNotNull())
        if (radiusM > MKPointsOfInterestRequestMaxRadius) return byText(c, radiusM, k.label, filter)
        val center = CLLocationCoordinate2DMake(c.lat, c.lon)
        val request = MKLocalPointsOfInterestRequest(centerCoordinate = center, radius = radiusM.toDouble())
        request.pointOfInterestFilter = filter
        return MKLocalSearch(pointsOfInterestRequest = request)
    }

    private fun byText(c: LatLon, radiusM: Int, text: String, filter: MKPointOfInterestFilter?): MKLocalSearch {
        val request = MKLocalSearchRequest()
        request.naturalLanguageQuery = text
        request.region = MKCoordinateRegionMakeWithDistance(CLLocationCoordinate2DMake(c.lat, c.lon), radiusM * 2.0, radiusM * 2.0)
        request.resultTypes = MKLocalSearchResultTypePointOfInterest
        if (filter != null) request.pointOfInterestFilter = filter
        return MKLocalSearch(request = request)
    }

    actual suspend fun search(c: LatLon, radiusM: Int, kinds: Set<NearbyKind>): NativeReply = withContext(Dispatchers.Main) {
        val others = NearbyKind.entries.filter { it != NearbyKind.SIGHT }.flatMap(::categories).filterNotNull().toSet()
        val parts = kinds.flatMap { k ->
            val main = async { run(byCategory(c, radiusM, k), k) { true } }
            // Lo que Apple ya da como bar, hotel… no pasa por lugar de interés.
            if (k == NearbyKind.SIGHT) listOf(main, async { run(byText(c, radiusM, k.label, null), k) { it !in others } }) else listOf(main)
        }.awaitAll()
        val ok = parts.mapNotNull { it.places }
        if (ok.isEmpty()) NativeReply(null, parts.firstNotNullOfOrNull { it.fail } ?: NetFail.OTHER)
        else NativeReply(ok.flatten().distinctBy { it.id }, incomplete = ok.size < parts.size)
    }

    private suspend fun run(search: MKLocalSearch, k: NearbyKind, keep: (String?) -> Boolean): NativeReply = suspendCancellableCoroutine { co ->
        search.startWithCompletionHandler { response, error ->
            val r = when {
                response != null -> NativeReply(response.mapItems.mapNotNull { i -> (i as? MKMapItem)?.takeIf { keep(it.pointOfInterestCategory) }?.let { place(it, k) } })
                error != null && nothing(error) -> NativeReply(emptyList())
                else -> NativeReply(null, error?.let(::netFail) ?: NetFail.OTHER)
            }
            if (co.isActive) co.resumeWith(Result.success(r))
        }
        co.invokeOnCancellation { search.cancel() }
    }

    /** Apple contesta con un error cuando no hay ningún lugar: no es un fallo. */
    private fun nothing(e: NSError) = e.domain == MKErrorDomain && e.code == MKErrorPlacemarkNotFound.toLong()

    private fun place(i: MKMapItem, k: NearbyKind): NearbyPlace {
        val m = i.placemark
        val (lat, lon) = m.coordinate.useContents { latitude to longitude }
        val street = listOfNotNull(m.thoroughfare, m.subThoroughfare).joinToString(" ")
        val name = i.name.orEmpty()
        return NearbyPlace(
            "apple/$lat,$lon/${k.key}/$name", k.key, name, lat, lon,
            address = listOf(street, m.locality.orEmpty()).filter { it.isNotBlank() }.joinToString(", "),
            website = i.url?.absoluteString?.takeIf { it.startsWith("http") }.orEmpty(),
            phone = i.phoneNumber.orEmpty(),
        )
    }
}
