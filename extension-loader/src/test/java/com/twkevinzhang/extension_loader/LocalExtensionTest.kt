package com.twkevinzhang.extension_loader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import com.twkevinzhang.extension_api.ImageQuality
import com.twkevinzhang.extension_api.Source
import com.twkevinzhang.extension_api.model.Board
import com.twkevinzhang.extension_api.model.BoardPage
import com.twkevinzhang.extension_api.model.BoardPageRequest
import com.twkevinzhang.extension_api.model.Thread
import com.twkevinzhang.extension_api.model.ThreadSummary

class LocalExtensionTest {

    private fun source(sourceName: String) = object : Source {
        override val id = sourceName
        override val name = sourceName
        override val language = "zh-TW"
        override val version = 1
        override val iconUrl = null
        override val defaultTimelineImage = ImageQuality.THUMBNAIL
        override val defaultDetailImage = ImageQuality.THUMBNAIL
        override val needsLogin = false
        override suspend fun getBoardPage(request: BoardPageRequest) = BoardPage(emptyList())
        override suspend fun getThreadSummaries(board: Board, page: Int) = emptyList<ThreadSummary>()
        override suspend fun getThread(summary: ThreadSummary) = Thread("", null, null, emptyList())
    }

    private fun installed(pkg: String, name: String, version: String, vararg sourceNames: String) =
        InstalledExtension(
            pkgName = pkg,
            name = name,
            versionName = version,
            versionCode = 1,
            lang = "zh-TW",
            sources = sourceNames.map(::source),
        )

    @Test fun `loaded package maps name version and source names`() {
        val result = mergeLocalExtensions(listOf(installed("a.pkg", "Alpha", "1.0", "S1", "S2")), emptyList()) { null }
        assertEquals(listOf(LocalExtension("a.pkg", "Alpha", "1.0", listOf("S1", "S2"), emptyList())), result)
    }

    @Test fun `loaded package prefers package label over its package name`() {
        val result = mergeLocalExtensions(listOf(installed("k.pkg", "k.pkg", "0.4.15", "S1")), emptyList()) {
            PackageLabel("NewsHub: Komica2", "0.4.15")
        }
        assertEquals("NewsHub: Komica2", result.single().name)
    }

    @Test fun `quarantined package uses package label and dedupes reasons`() {
        val quarantined = listOf(
            QuarantinedExtension("p.pkg", "S1", "bad perm"),
            QuarantinedExtension("p.pkg", "S2", "bad perm"),
        )
        val result = mergeLocalExtensions(emptyList(), quarantined) { PackageLabel("PTT", "0.4.10") }
        assertEquals(listOf(LocalExtension("p.pkg", "PTT", "0.4.10", emptyList(), listOf("bad perm"))), result)
        assertTrue(result.single().isQuarantined)
    }

    @Test fun `partially quarantined package merges into one quarantined entry`() {
        val result = mergeLocalExtensions(
            listOf(installed("a.pkg", "Alpha", "1.0", "S1")),
            listOf(QuarantinedExtension("a.pkg", "S2", "Duplicate global Source id")),
        ) { null }
        assertEquals(
            listOf(LocalExtension("a.pkg", "Alpha", "1.0", listOf("S1"), listOf("Duplicate global Source id"))),
            result,
        )
    }

    @Test fun `missing package label falls back to package name`() {
        val result = mergeLocalExtensions(emptyList(), listOf(QuarantinedExtension("gone.pkg", null, "x"))) { null }
        assertEquals(LocalExtension("gone.pkg", "gone.pkg", "", emptyList(), listOf("x")), result.single())
    }

    @Test fun `entries sorted by name ignoring case`() {
        val result = mergeLocalExtensions(listOf(installed("b", "beta", "1"), installed("a", "Alpha", "1")), emptyList()) { null }
        assertEquals(listOf("Alpha", "beta"), result.map { it.name })
    }
}
