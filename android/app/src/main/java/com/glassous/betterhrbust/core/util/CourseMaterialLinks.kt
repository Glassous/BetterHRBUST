package com.glassous.betterhrbust.core.util

import java.net.URLEncoder
import java.text.Normalizer
import java.util.Locale

internal object CourseMaterialLinks {
    data class Article(val title:String, val url:String, val attachments:List<String> = emptyList())
    data class Link(val label:String,val url:String)
    private fun encoded(s:String)=URLEncoder.encode(s,"UTF-8")
    fun community(name:String):List<Link> {
        val c=name.trim(); if(c.isEmpty())return emptyList()
        val base="https://hrbustnekohub.vodyanitsa.top/#/?course="+encoded(c)
        return listOf("历年真题","学长笔记","实验报告","").map { tag ->
            if(tag.isEmpty()) Link("全部资料",base) else Link(tag,base+"&tag="+encoded(tag))
        }
    }

    private val spaces=Regex("\\s+")
    private val ext=Regex("\\.(?:docx?|xlsx?|pptx?|pdf|zip|rar|7z)$")
    private val quoted=Regex("《([^《》]+)》")
    private fun key(t:String)=Normalizer.normalize(t,Normalizer.Form.NFKC).trim().replace(spaces," ").lowercase(Locale.ROOT)
    fun school(id:String, name:String, articles:List<Article>):List<Article> {
        val code=key(id);val n=key(name)
        val token=if(code.codePointCount(0,code.length)>=3) Regex("(^|[^\\p{L}\\p{N}_-])"+Regex.escape(code)+"($|[^\\p{L}\\p{N}_-])") else null
        fun matches(title:String):Boolean {
            val s=ext.replace(key(title),"")
            return token?.containsMatchIn(s)==true || (n.isNotEmpty() && (s==n || quoted.findAll(s).any{it.groupValues[1].trim()==n}))
        }
        return articles.filter{matches(it.title)||it.attachments.any(::matches)}
    }
}
