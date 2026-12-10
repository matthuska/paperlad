package io.github.matthuska.paperlad.data.uploads

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SharedFilesTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test
    fun extensionFromMimeType() {
        assertEquals("pdf", SharedFiles.extensionFor("application/pdf", null))
        assertEquals("jpg", SharedFiles.extensionFor("image/jpeg", "photo.JPEG"))
        assertEquals("png", SharedFiles.extensionFor("IMAGE/PNG", null))
    }

    @Test
    fun extensionFallsBackToName() {
        assertEquals("pdf", SharedFiles.extensionFor("application/octet-stream", "Invoice.PDF"))
        assertEquals("jpg", SharedFiles.extensionFor(null, "IMG_1.jpeg"))
        assertEquals("tiff", SharedFiles.extensionFor(null, "fax.tif"))
    }

    @Test
    fun unsupportedFilesAreRejected() {
        assertNull(SharedFiles.extensionFor("text/plain", "notes.txt"))
        assertNull(SharedFiles.extensionFor("image/heic", "IMG_2.heic"))
        assertNull(SharedFiles.extensionFor(null, null))
    }

    @Test
    fun targetKeepsOriginalName() {
        val file = SharedFiles.targetFile(tmp.root, "Dentist invoice.pdf", "pdf", "Shared")
        assertEquals("Dentist invoice.pdf", file.name)
    }

    @Test
    fun targetSanitisesAndFallsBack() {
        assertEquals("a_b_c.jpg", SharedFiles.targetFile(tmp.root, "a/b:c.jpeg", "jpg", "Shared").name)
        assertEquals("hidden.pdf", SharedFiles.targetFile(tmp.root, "..hidden.pdf", "pdf", "Shared").name)
        assertEquals("Shared.pdf", SharedFiles.targetFile(tmp.root, null, "pdf", "Shared").name)
        assertEquals("Shared.pdf", SharedFiles.targetFile(tmp.root, "   .pdf", "pdf", "Shared").name)
    }

    @Test
    fun targetDoesNotOverwrite() {
        tmp.newFile("Receipt.pdf")
        tmp.newFile("Receipt (2).pdf")
        assertEquals("Receipt (3).pdf", SharedFiles.targetFile(tmp.root, "Receipt.pdf", "pdf", "Shared").name)
    }
}
