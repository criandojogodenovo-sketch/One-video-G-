package com.onevideog.editor.editor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * v0.12.2 (PONTO 8 — «carregar as fontes só quando preciso»): the resolved
 * typefaces live in a bounded LRU — a text layer never re-reads its font
 * file per layout, and the cache can never grow without bound.
 */
class TypefaceLruCacheTest {

    @Test
    fun `bounded - the eldest entry leaves when full`() {
        val c = TypefaceLruCache<String, Int>(3)
        for (i in 0 until 5) c.put("k$i", i)
        assertEquals(3, c.size)
        assertNull(c.get("k0"))
        assertNull(c.get("k1"))
        assertEquals(2, c.get("k2"))
    }

    @Test
    fun `least recently USED leaves - a get refreshes an entry`() {
        val c = TypefaceLruCache<String, Int>(2)
        c.put("a", 1)
        c.put("b", 2)
        assertEquals(1, c.get("a"))      // a is now the most recent
        c.put("c", 3)                    // b is the least recent → leaves
        assertNull(c.get("b"))
        assertEquals(1, c.get("a"))
        assertEquals(3, c.get("c"))
    }

    @Test
    fun `clear empties the cache`() {
        val c = TypefaceLruCache<String, Int>(8)
        c.put("a", 1)
        c.clear()
        assertEquals(0, c.size)
    }
}
