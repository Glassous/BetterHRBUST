package com.glassous.betterhrbust

import com.glassous.betterhrbust.data.repository.ElectiveRepository
import com.glassous.betterhrbust.data.repository.ElectiveState
import com.glassous.betterhrbust.data.repository.ElectiveStatus
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.*
import org.junit.Test

class ElectiveRepositoryTest {
    @Test
    fun parseClosedEntry() {
        val html = "<html><head><title>错误提示</title></head><body><div id='content_margin'>现在不能选课！</div></body></html>"
        val meta = ElectiveRepository.parseEntry(html)
        assertEquals(ElectiveState.CLOSED, meta.state)
        assertEquals("现在不能选课！", meta.message)
    }

    @Test
    fun parseOpenEntryAndJsonp() {
        val html = """
            <html><head><title>选课</title></head><body>
            <ul id="navbar"><li><a name="courseprop" data-prop="2" title="2027春 任选">任选选课</a></li></ul>
            <script>
              var batchMaxnum = parseInt("2.0");
              var captchaCode = true;
              var student = {"userid":"100","classid":"28008","studentAreaId":"353"};
              var filterFreeGroupList = "";
              filterFreeGroupList = filterFreeGroupList + "194160555,194160556";
              $.ajax({ url: "./electiveMgs.do" });
            </script></body></html>
        """.trimIndent()
        val meta = ElectiveRepository.parseEntry(html)
        assertEquals(ElectiveState.OPEN, meta.state)
        assertEquals(2, meta.batchMaxNum)
        assertEquals(listOf("194160555", "194160556"), meta.filterFreeGroups)
        assertEquals("""[{"epid":"1"}]""", ElectiveRepository.parseJsonp("""jcallback([{"epid":"1"}]);"""))
    }

    @Test
    fun checkDropRulesAndSentinels() {
        val msg = ElectiveRepository.parseMessages(
            """{"stime":"2026-12-26 08:00","limit":[{"eproperty":"正常考试","courseprop":"任选","creditmax":"3.0","amountmax":"2"},{}],"selectcoursecontrol":[{}]}"""
        )
        assertEquals(1, msg.limits.size)
        assertTrue(msg.controlNotes.isEmpty())

        val vis = Json.parseToJsonElement("""{"fVisible":"0"}""").jsonObject
        assertFalse(ElectiveRepository.checkCanDrop(ElectiveStatus(isDel = "1"), vis, 2, "0", "0").first)
        assertTrue(ElectiveRepository.checkCanDrop(ElectiveStatus(isDel = "0"), vis, 2, "0", "0").first)
    }

    @Test
    fun parseSessionExpiredAndInnerSubmitStatus() {
        val expiredHtml = "<html><head><title>登录信息失效，请重新登录！</title></head><body>登录信息失效，请重新登录！</body></html>"
        assertEquals(ElectiveState.SESSION_EXPIRED, ElectiveRepository.parseEntry(expiredHtml).state)

        val fullFail = ElectiveRepository.parseSubmitResult(
            """{ "status":"0", "result": { "type":"2", "status":"1", "pcourseid":"000115MO99N0", "coursename":"测试课程", "epid":"235295232", "message":"课容量已满！" } }"""
        )
        assertEquals(1, fullFail.status)
        assertTrue(fullFail.message.contains("课容量已满"))

        val ok = ElectiveRepository.parseSubmitResult(
            """{ "status":"0", "result": { "type":"1", "status":"0", "pcourseid":"000115PO01W0", "coursename":"测试课程2", "epid":"235365951", "message":"选课成功" } }"""
        )
        assertEquals(0, ok.status)
        assertTrue(ok.message.contains("选课成功"))
    }
}
