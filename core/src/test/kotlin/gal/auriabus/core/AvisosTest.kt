package gal.auriabus.core

import gal.auriabus.core.avanza.AvanzaAvisos
import gal.auriabus.core.avanza.AvanzaException
import gal.auriabus.core.html.Html
import org.junit.Assert
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HtmlTest {
    @Test fun stripsTagsAndKeepsParagraphs() {
        val text = Html.text("<p>Una <b>liña</b> cortada.</p>\n<p>Outra&nbsp;liña.<br>E a seguinte.</p>")
        assertEquals("Una liña cortada.\n\nOutra liña.\nE a seguinte.", text)
    }

    @Test fun dropsScriptsAndStyles() {
        assertEquals("Aviso", Html.text("<style>p { color: red; }</style><script>var a = 1 < 2;</script><p>Aviso</p>"))
    }

    @Test fun decodesEntities() {
        assertEquals("«A & B» – 5 € ñ ó", Html.decodeEntities("&laquo;A &amp; B&raquo; &ndash; 5 &euro; &#241; &#xF3;"))
    }

    @Test fun collapsesBlankLines() {
        assertEquals("Un\n\nDous", Html.text("<p>Un</p><p>&nbsp;</p><p>&nbsp;</p><p>Dous</p>"))
    }
}

class AvisosTest {
    private val avisos = AvanzaAvisos.parse(resource("avisos.html"))

    @Test fun readsEveryNotice() {
        assertEquals(
            listOf(
                "SERVIZO MOUCHO NOITEBOA E NOITEVELLA",
                "HORARIOS COMEZO E REMATE DOS SERVIZOS NOITEBOA E NOITEVELLA",
                "TREN TURISTICO DE NADAL",
                "DESFILE DE PAPA NOEL 2026",
                "ACTIVIDADES DE NADAL EN SEIXALBO",
                "OBRAS NA RUA VASCO DIAZ TANCO",
                "CORTE DE TRÁFICO NA ESTRADA DO SEMINARIO",
            ),
            avisos.map { it.title },
        )
    }

    @Test fun readsBodyAsPlainText() {
        val aviso = avisos.first { it.title.startsWith("ACTIVIDADES") }
        assertTrue(aviso.body, aviso.body.startsWith("Comunícase a os usuarios do transporte urbano de Ourense,"))
        assertTrue(aviso.body, "A liña 3 “Santa Cruz – Cumial”" in aviso.body)
        assertTrue(aviso.body, aviso.body.endsWith("Ourense,16 de Decembro de 2026"))
        assertTrue(aviso.body, "<span" !in aviso.body && "&nbsp;" !in aviso.body)
    }

    @Test fun keepsListItemsOnTheirOwnLine() {
        val aviso = avisos.first { it.title.startsWith("CORTE") }
        assertTrue(aviso.body, aviso.body.lines().any { it.startsWith("Sentido Ceboliño:") })
        assertTrue(aviso.body, aviso.body.lines().any { it.startsWith("Sentido Reza:") })
    }

    @Test fun picksUpEmbeddedImages() {
        // Muchos avisos son solo un cartel incrustado en base64.
        val soloImagen = avisos.first { it.title.startsWith("TREN") }
        assertEquals("", soloImagen.body)
        assertEquals(1, soloImagen.images.size)
        assertTrue(soloImagen.images.single().startsWith("data:image/png;base64,"))
        assertEquals(1, avisos.first { it.title.startsWith("DESFILE") }.images.size)
        assertEquals(0, avisos.first { it.title.startsWith("CORTE") }.images.size)
    }

    @Test fun doesNotMixNoticesTogether() {
        // El cuerpo de un aviso no puede arrastrar el título del siguiente panel.
        for (aviso in avisos) assertTrue(aviso.title, avisos.none { it !== aviso && it.title in aviso.body })
    }

    @Test fun idIsStableAndUnique() {
        assertEquals("desfile-de-papa-noel-2026", avisos.first { it.title.startsWith("DESFILE") }.id)
        assertEquals(avisos.size, avisos.map { it.id }.toSet().size)
        assertEquals(avisos.map { it.id }, AvanzaAvisos.parse(resource("avisos.html")).map { it.id })
    }

    @Test fun hashChangesWithTheContent() {
        val aviso = avisos.first { it.title.startsWith("OBRAS") }
        assertEquals(aviso.hash, aviso.copy().hash)
        assertNotEquals(aviso.hash, aviso.copy(body = aviso.body + " Actualizado.").hash)
        assertNotEquals(aviso.hash, aviso.copy(images = listOf("data:image/png;base64,AAAA")).hash)
    }

    @Test fun rejectsAPageItNoLongerUnderstands() {
        for (bad in listOf("", "<html><body>Mantemento</body></html>", "<div class=\"tab-pane\">sen título</div>")) {
            try {
                AvanzaAvisos.parse(bad)
                Assert.fail("debería fallar con: $bad")
            } catch (e: AvanzaException) {
                // esperado
            }
        }
    }
}
