package com.glassous.betterhrbust.feature.nekohub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NekoHubDownloadHelperTest {

    @Test
    fun `detects presigned attachment download URLs`() {
        val presigned = "https://oss.example.com/bucket/mat.pdf?X-Amz-Signature=abc&response-content-disposition=attachment%3B%20filename%2A%3DUTF-8%27%27%25E5%25A4%258D%25E5%258F%2598%25E5%2587%25BD%25E6%2595%25B0%25E6%2594%25BB%25E7%2595%25A5.pdf"
        assertTrue(isNekoHubDownloadUrl(presigned))
        assertTrue(isNekoHubDownloadUrl("blob:https://hrbustnekohub.vodyanitsa.top/1234"))
        assertFalse(isNekoHubDownloadUrl("https://oss.example.com/bucket/mat.pdf?response-content-disposition=inline"))
        assertFalse(isNekoHubDownloadUrl("https://github.com/Glassous/BetterHRBUST"))
    }

    @Test
    fun `extracts UTF-8 filename from presigned query or Content-Disposition`() {
        val presigned = "https://oss.example.com/bucket/raw-key?response-content-disposition=attachment%3B%20filename%2A%3DUTF-8%27%27%25E5%25A4%258D%25E5%258F%2598%25E5%2587%25BD%25E6%2595%25B0%25E6%2594%25BB%25E7%2595%25A5.pdf"
        assertEquals("复变函数攻略.pdf", resolveDownloadFileName(presigned))

        assertEquals(
            "高数笔记.zip",
            resolveDownloadFileName(
                rawUrl = "https://oss.example.com/file",
                contentDisposition = """attachment; filename="高数笔记.zip""""
            )
        )

        assertEquals(
            "lecture.pdf",
            resolveDownloadFileName(
                rawUrl = "https://oss.example.com/files/lecture",
                mimeType = "application/pdf"
            )
        )
    }
}
