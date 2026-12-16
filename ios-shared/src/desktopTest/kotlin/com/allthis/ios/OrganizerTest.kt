package com.allthis.ios
import com.allthis.ios.data.Store
import com.allthis.ios.data.CountdownEvent
import com.allthis.ios.ui.remaining
import com.allthis.ios.ui.eventProgress
import kotlinx.datetime.LocalDate
import kotlin.test.*

class OrganizerTest {
    @Test fun progressAndLeapDay() {
        val e = CountdownEvent("one", "Evento", "2028-02-28", "2028-03-01")
        assertEquals(1, remaining(e.date, LocalDate.parse("2028-02-29")))
        assertEquals(1f - 1f / 365, eventProgress(e, LocalDate.parse("2028-02-29")), 0.0001f)
        assertEquals(1f, eventProgress(e, LocalDate.parse("2028-03-01")))
    }
    @Test fun persistence() {
        val dir = kotlin.io.path.createTempDirectory("allthis-organizer").toFile()
        System.setProperty("allthis.ios.dir", dir.path)
        val s = Store()
        s.saveEvent(null, "Casa", "2027-01-29")
        val id = s.data.value.events.single().id
        s.saveEvent(id, "Mudanza", "2027-02-01")
        s.addShopping("Leche", "2")
        s.toggleShopping(s.data.value.shopping.single().id)
        val data = Store().data.value
        assertEquals("Mudanza", data.events.single().title)
        assertTrue(data.shopping.single().done)
        assertEquals("2", data.shopping.single().quantity)
    }
}
