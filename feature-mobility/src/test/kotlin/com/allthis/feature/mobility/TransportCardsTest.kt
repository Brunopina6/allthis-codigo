package com.allthis.feature.mobility

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TransportCardsTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test fun sinLaAppOficialAbreSuFichaDeGooglePlay() {
        assertFalse(TransportCards.batInstalled(context))
        val i = TransportCards.batIntent(context)
        assertEquals(Intent.ACTION_VIEW, i.action)
        assertEquals("https://play.google.com/store/apps/details?id=eus.ctb.batnfcapp", i.dataString)
    }

    @Test fun conLaAppOficialLaAbre() {
        val c = ComponentName(TransportCards.BAT_APP, "${TransportCards.BAT_APP}.Main")
        shadowOf(context.packageManager).apply {
            addActivityIfNotPresent(c)
            addIntentFilterForActivity(c, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
        }
        assertTrue(TransportCards.batInstalled(context))
        assertEquals(TransportCards.BAT_APP, TransportCards.batIntent(context).component?.packageName)
    }

    @Test fun soloPaginasOficiales() {
        val ok = listOf("https://www.vitoria-gasteiz.org/", "https://www.ctb.eus/", "https://www.mugi.eus/")
        assertTrue(TransportCards.pages.all { p -> ok.any(p.url::startsWith) })
    }

    /** Desde Android 11, sin declararla en el manifiesto la app instalada parecería no estarlo. */
    @Test fun elManifiestoDeclaraLaAppOficial() {
        assertTrue(java.io.File("src/main/AndroidManifest.xml").readText().contains("<package android:name=\"${TransportCards.BAT_APP}\" />"))
    }
}
