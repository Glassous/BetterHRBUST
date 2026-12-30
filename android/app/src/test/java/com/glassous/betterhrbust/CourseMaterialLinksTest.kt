package com.glassous.betterhrbust
import com.glassous.betterhrbust.core.util.CourseMaterialLinks
import java.io.File
import java.net.URI
import java.net.URLDecoder
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class CourseMaterialLinksTest{
 @Test fun matchAndDecodeRealSiteQuery(){
  val file=generateSequence(File(System.getProperty("user.dir")).absoluteFile){it.parentFile}.map{File(it,"shared/parity/scenarios/course-material-links.json")}.first{it.isFile}
  val f=Json.parseToJsonElement(file.readText()).jsonObject
  fun JsonObject.text(field:String)=getValue(field).jsonPrimitive.content
  val articles=f.getValue("articles").jsonArray.map{it.jsonObject}.map{r->CourseMaterialLinks.Article(r.text("title"),r.text("url"),r.getValue("attachments").jsonArray.map{it.jsonPrimitive.content})}
  for(c in f.getValue("cases").jsonArray.map{it.jsonObject}){
   assertEquals(c.text("name"),c.getValue("paths").jsonArray.map{it.jsonPrimitive.content},CourseMaterialLinks.school(c.text("id"),c.text("name"),articles).map{it.url.substringAfterLast("/")})
  }
  val name=f.text("communityName");val links=CourseMaterialLinks.community(" $name ")
  assertEquals(listOf("历年真题","学长笔记","实验报告","全部资料"),links.map{it.label})
  assertTrue(CourseMaterialLinks.community(" ").isEmpty())
  links.forEachIndexed{i,l->
    val uri=URI(l.url);assertEquals("https",uri.scheme);assertEquals("hrbustnekohub.vodyanitsa.top",uri.host);assertNull(uri.query)
    val query=uri.rawFragment.removePrefix("/?").split("&").associate{val p=it.split("=",limit=2);p[0] to URLDecoder.decode(p[1],"UTF-8")}
    assertEquals(name,query["course"]);assertEquals(if(i<3)2 else 1,query.size)
    if(i<3)assertEquals(l.label,query["tag"])
  }
 }
}
