package moe.n4tsu.agyremote.ui.chat

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class GeneratedImageSupportTest {

    @Test
    fun parsesSavedAtStandaloneAndInlineMarkdownImages() {
        val saved = GeneratedImageSupport.parseStandaloneImageLine(
            "Generated image is saved at: `/data/user/0/moe.n4tsu.agyremote/files/home/.gemini/antigravity/brain/abc/render.png`",
        )
        assertNotNull(saved)
        assertEquals("/data/user/0/moe.n4tsu.agyremote/files/home/.gemini/antigravity/brain/abc/render.png", saved!!.source)
        assertEquals("render.png", saved.alt)

        val ptSaved = GeneratedImageSupport.parseStandaloneImageLine(
            "**Imagem gerada salva em:** /root/workspace/out.webp",
        )
        assertNotNull(ptSaved)
        assertEquals("/root/workspace/out.webp", ptSaved!!.source)
        assertEquals("image/webp", GeneratedImageSupport.mimeTypeForSource(ptSaved.source))

        val pathOnly = GeneratedImageSupport.parseStandaloneImageLine("/tmp/sample.JPG")
        assertNotNull(pathOnly)
        assertEquals("jpg", GeneratedImageSupport.extensionOf(pathOnly!!.source))

        assertNull(GeneratedImageSupport.parseStandaloneImageLine("/tmp/secret.json"))

        val mixed = GeneratedImageSupport.splitLineWithMarkdownImages(
            "Aqui está: ![Banner](file:///root/workspace/banner.png) pronto!",
        )
        assertEquals(3, mixed.size)
        assertTrue(mixed[0] is ImageLineSegment.Text)
        assertEquals(
            ExtractedImageRef("Banner", "file:///root/workspace/banner.png"),
            (mixed[1] as ImageLineSegment.Image).ref,
        )
        assertTrue(mixed[2] is ImageLineSegment.Text)
    }

    @Test
    fun markdownParserEmitsImageBlocksAndDeduplicates() {
        val blocks = MarkdownParser.parse(
            """
            Veja a imagem:
            ![Hero](/root/workspace/hero.png)
            Generated image is saved at: /root/workspace/hero.png
            ![Segundo](/root/workspace/other.jpg)
            """.trimIndent(),
        )
        val images = blocks.filterIsInstance<MdKind.Image>()
        assertEquals(2, images.size)
        assertEquals("/root/workspace/hero.png", images[0].source)
        assertEquals("/root/workspace/other.jpg", images[1].source)
    }

    @Test
    fun enforcesSafeRootsAndImageExtensionsIncludingBrainDirs() {
        val roots = listOf("/app/files/home", "/app/files/dots", "/app/cache/shared")
        assertTrue(
            GeneratedImageSupport.isImagePathInsideAllowedRoots(
                "/app/files/home/.gemini/antigravity/brain/conv/img_1.png",
                roots,
            ),
        )
        assertTrue(
            GeneratedImageSupport.isImagePathInsideAllowedRoots(
                "/app/files/home/.gemini/antigravity-cli/brain/conv/img_2.webp",
                roots,
            ),
        )
        assertTrue(
            GeneratedImageSupport.isImagePathInsideAllowedRoots(
                "/app/files/dots/avatar.jpg",
                roots,
            ),
        )
        // Non-image files inside brain dirs must stay blocked
        assertFalse(
            GeneratedImageSupport.isImagePathInsideAllowedRoots(
                "/app/files/home/.gemini/antigravity/brain/conv/credentials.json",
                roots,
            ),
        )
        // Sensitive segments outside brain dirs must stay blocked
        assertFalse(
            GeneratedImageSupport.isImagePathInsideAllowedRoots(
                "/app/files/home/.gemini/oauth/token.png",
                roots,
            ),
        )
        assertFalse(
            GeneratedImageSupport.isImagePathInsideAllowedRoots(
                "/app/files/home/plugin_data/secret.png",
                roots,
            ),
        )
        // Path outside roots must stay blocked
        assertFalse(
            GeneratedImageSupport.isImagePathInsideAllowedRoots(
                "/etc/passwd.png",
                roots,
            ),
        )
    }

    @Test
    fun decodesValidBoundedDataUrisAndRejectsOversizedOrInvalid() {
        val bytes = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        val uri = "data:image/png;base64," + Base64.getEncoder().encodeToString(bytes)
        assertTrue(GeneratedImageSupport.isDataUri(uri))
        assertTrue(GeneratedImageSupport.isSupportedImageSource(uri))
        assertArrayEquals(bytes, GeneratedImageSupport.decodeDataUriBytes(uri))
        assertNull(GeneratedImageSupport.decodeDataUriBytes(uri, maxBytes = 4))
        assertNull(GeneratedImageSupport.decodeDataUriBytes("data:image/svg+xml;base64,PHN2Zz4="))
        assertNull(GeneratedImageSupport.decodeDataUriBytes("data:image/png;base64,!!!invalid!!!"))
    }
}
