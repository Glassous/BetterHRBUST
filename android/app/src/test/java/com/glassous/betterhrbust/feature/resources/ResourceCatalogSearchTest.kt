package com.glassous.betterhrbust.feature.resources

import org.junit.Assert.*
import org.junit.Test

class ResourceCatalogSearchTest {
    private val forms = ResourceItem("1", "主动降级、休学、复学、退学办理流程", "学籍管理", "", "", listOf(
        ResourceFile("哈尔滨理工大学学籍异动告知单.doc", "notice"), ResourceFile("哈尔滨理工大学学籍异动申请表.doc", "form")))
    private val covers = ResourceItem("2", "毕业设计封皮", "实践教学", "", "", listOf(
        ResourceFile("封皮8K.doc", "8k"), ResourceFile("封皮B5.doc", "b5")))
    private val empty = ResourceItem("3", "缓考说明", "教务管理", "", "", emptyList())
    private val rows = listOf(forms, covers, empty)

    @Test fun filenameOnlyReturnsTheMatchingFileAndArticle() {
        val row = searchPublicCatalog(rows, "学籍异动告知单", "").single()
        assertEquals(forms.title, row.title)
        assertEquals(listOf(forms.files.first()), row.files)
        assertEquals(2, forms.files.size)
    }

    @Test fun titleOrEmptyQueryRetainsAllOriginalAttachmentsAndOrder() {
        assertSame(covers, searchPublicCatalog(rows, "毕业设计封皮", "").single())
        assertEquals(rows, searchPublicCatalog(rows, "　", ""))
        assertSame(empty, searchPublicCatalog(rows, "缓考", "").single())
    }

    @Test fun filenameSearchNormalizesWidthAndCaseButNeverIgnoresCategory() {
        assertEquals("8k", searchPublicCatalog(rows, " 封皮８ｋ ", "实践教学").single().files.single().url)
        assertTrue(searchPublicCatalog(rows, "封皮８ｋ", "学籍管理").isEmpty())
        assertTrue(searchPublicCatalog(rows, "不存在的表", "").isEmpty())
    }
}
