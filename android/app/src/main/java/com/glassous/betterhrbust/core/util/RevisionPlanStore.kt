package com.glassous.betterhrbust.core.util

import android.content.Context

/** Local-only revision progress is scoped to the verified academic account. */
class RevisionPlanStore(context: Context) {
    private val prefs=context.applicationContext.getSharedPreferences("revision_planner_v1", Context.MODE_PRIVATE)
    private fun key(owner:String):String { require(owner.isNotBlank()){"尚未同步学籍账号"}; return "plan:"+owner.trim() }
    fun hasPlan(owner:String):Boolean=owner.isNotBlank()&&prefs.contains(key(owner))
    fun load(owner:String):RevisionPlan=synchronized(lock) {
        val raw=prefs.getString(key(owner),null)?:return@synchronized RevisionPlan()
        RevisionPlanner.decode(raw)?:error("本地复习计划格式异常；原记录未被修改")
    }
    fun mutate(owner:String,action:RevisionAction):RevisionPlan=synchronized(lock) {
        val next=RevisionPlanner.update(load(owner),action)
        check(prefs.edit().putString(key(owner),RevisionPlanner.encode(next)).commit()){"未能保存本地复习计划"}
        next
    }
    companion object { private val lock=Any() }
}
