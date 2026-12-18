package com.ferlagod.musika.data

import com.ferlagod.musika.data.remote.HtmlEntities
import org.junit.Assert.assertEquals
import org.junit.Test

class HtmlEntitiesTest {
    @Test fun `entidades con nombre`() {
        assertEquals("L'Enfant Sauvage", HtmlEntities.decode("L&apos;Enfant Sauvage"))
        assertEquals("Tom & Jerry \"x\" <y>", HtmlEntities.decode("Tom &amp; Jerry &quot;x&quot; &lt;y&gt;"))
    }

    @Test fun `entidades numericas decimales y hexadecimales`() {
        assertEquals("Beyoncé", HtmlEntities.decode("Beyonc&#233;"))
        assertEquals("Beyoncé", HtmlEntities.decode("Beyonc&#xE9;"))
        assertEquals("It's", HtmlEntities.decode("It&#39;s"))
    }

    @Test fun `texto sin entidades o con ampersand suelto no cambia`() {
        assertEquals("AC/DC", HtmlEntities.decode("AC/DC"))
        assertEquals("Simon & Garfunkel", HtmlEntities.decode("Simon & Garfunkel"))
        assertEquals("&desconocida;", HtmlEntities.decode("&desconocida;"))
    }
}
