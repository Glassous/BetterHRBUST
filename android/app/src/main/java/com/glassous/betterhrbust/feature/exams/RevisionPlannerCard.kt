package com.glassous.betterhrbust.feature.exams

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.glassous.betterhrbust.BetterHrbustApp
import com.glassous.betterhrbust.core.model.CurrentCourseItem
import com.glassous.betterhrbust.core.model.ExamItem
import com.glassous.betterhrbust.core.ui.components.defaultTonalCardColor
import com.glassous.betterhrbust.core.ui.theme.AppShapes
import com.glassous.betterhrbust.core.util.*
import com.glassous.betterhrbust.wear.WearSnapshotPublisher
import com.glassous.betterhrbust.widget.WidgetDataSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant

@Composable
fun RevisionPlannerCard(owner:String,loginAt:Long,exams:List<ExamItem>,courses:List<CurrentCourseItem>,sourceReady:Boolean,modifier:Modifier=Modifier) {
    val context=LocalContext.current.applicationContext
    val app=remember{BetterHrbustApp.instance}
    val store=remember(context){RevisionPlanStore(context)}
    val scope=rememberCoroutineScope()
    val activeOwner by rememberUpdatedState(owner)
    val activeLogin by rememberUpdatedState(loginAt)
    var plan by remember(owner,loginAt){mutableStateOf(RevisionPlan())}
    var expanded by remember(owner,loginAt){mutableStateOf(false)}
    var loaded by remember(owner,loginAt){mutableStateOf(false)}
    var reloadNonce by remember(owner,loginAt){mutableIntStateOf(0)}
    var busy by remember(owner,loginAt){mutableStateOf(false)}
    var errorText by remember(owner,loginAt){mutableStateOf("")}
    var budgetText by remember(owner,loginAt){mutableStateOf("180")}
    var showFuture by remember(owner){mutableStateOf(false)}
    var now by remember{mutableStateOf(Instant.now())}
    LaunchedEffect(Unit){while(true){now=Instant.now();delay(30_000)}}
    LaunchedEffect(owner,loginAt,reloadNonce){
        loaded=false;errorText=""
        if(owner.isNotBlank()){
            try{
                val saved=withContext(Dispatchers.IO){store.load(owner)}
                if(activeOwner==owner&&activeLogin==loginAt){plan=saved;budgetText=saved.budget.toString();loaded=true}
            }catch(cancelled:CancellationException){throw cancelled}
            catch(e:Exception){if(activeOwner==owner&&activeLogin==loginAt)errorText=e.message?:"无法读取复习计划"}
        }
    }
    val entries=remember(exams,courses,now){
        RevisionPlanner.exams(exams.map{RevisionExamInput(it.courseId,it.courseName,it.time,it.location,it.property)},
            courses.map{RevisionCourseInput(it.courseId,it.courseName,it.credit,it.examWay,it.property)},now)
    }
    val allocation=remember(entries,plan,now){RevisionPlanner.allocate(entries,plan,now)}
    val progress=remember(entries,plan){RevisionPlanner.progress(entries.flatMap{RevisionPlanner.tasks(plan,it)})}
    val today=allocation.days.firstOrNull{it.day==allocation.today}
    val future=allocation.days.filter{it.day!=allocation.today}
    fun mutate(action:RevisionAction,onSaved:()->Unit = {}) {
        if(!loaded||busy||owner.isBlank()||!sourceReady)return
        busy=true
        scope.launch {
            try{
                val saved=withContext(Dispatchers.IO){
                    val prefs=app.preferencesManager.preferencesFlow.first()
                    check(prefs.studentId==owner&&prefs.lastLoginAt==loginAt){"账号已变更，请重新打开计划"}
                    store.mutate(owner,action)
                }
                if(activeOwner==owner&&activeLogin==loginAt){
                    plan=saved;budgetText=saved.budget.toString();errorText="";onSaved()
                    withContext(Dispatchers.IO){
                        try { WidgetDataSource.load(context)?.let{WearSnapshotPublisher.publishAsync(context,it)} }
                        catch(cancelled:CancellationException){throw cancelled}
                        catch(_:Exception){ /* 手表同步失败不影响已确认的本地保存。 */ }
                    }
                }
            }catch(cancelled:CancellationException){throw cancelled}
            catch(e:Exception){if(activeOwner==owner&&activeLogin==loginAt)errorText=e.message?:"保存失败，请重试"}
            finally{if(activeOwner==owner&&activeLogin==loginAt)busy=false}
        }
    }
    Card(modifier=modifier.fillMaxWidth(),shape=AppShapes.BentoCard,colors=CardDefaults.cardColors(containerColor=defaultTonalCardColor())){
        Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                Column(Modifier.weight(1f)){
                    Text("期末复习计划",style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.SemiBold)
                    Text(if(!sourceReady)"等待确认考试安排" else if(entries.isEmpty())"根据真实考试日程制定复习任务" else "${entries.size} 门待考 · 今日 ${today?.total?:0} 分钟",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick={expanded=!expanded}){Text(if(expanded)"收起" else "打开")}
            }
            if(expanded){
                if(errorText.isNotBlank())Text(errorText,color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodySmall)
                if(owner.isBlank()){Text("同步学籍账号后可建立复习计划。");return@Column}
                if(!loaded){
                    if(errorText.isBlank())Text("正在读取本地计划…") else TextButton(onClick={reloadNonce++}){Text("重新读取")}
                    return@Column
                }
                if(!sourceReady){
                    Text("考试安排尚未确认，请同步后再制定计划。")
                }else if(entries.isEmpty()){
                    Text("目前没有可安排的近期考试")
                }else{
                    Surface(color=MaterialTheme.colorScheme.primaryContainer,shape=AppShapes.BentoCard,modifier=Modifier.fillMaxWidth()){
                        Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                            Text("复习进度",style=MaterialTheme.typography.labelMedium)
                            Text("${progress.done} / ${progress.total} 分钟",style=MaterialTheme.typography.headlineSmall,fontWeight=FontWeight.Bold)
                            LinearProgressIndicator(progress={if(progress.total>0)progress.done.toFloat()/progress.total else 0f},modifier=Modifier.fillMaxWidth())
                        }
                    }
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.CenterVertically){
                        OutlinedTextField(value=budgetText,onValueChange={budgetText=it.take(3)},label={Text("每日预算（分钟）")},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),singleLine=true,modifier=Modifier.weight(1f))
                        FilledTonalButton(onClick={
                            val value=budgetText.toIntOrNull()
                            if(value==null||value !in 15..480)errorText="每日预算为15–480分钟" else mutate(RevisionAction("budget",value=value))
                        },enabled=!busy){Text("应用")}
                    }
                    Text("今天：${today?.total?:0} / ${plan.budget} 分钟",style=MaterialTheme.typography.titleSmall,fontWeight=FontWeight.SemiBold)
                    if(today==null)Text("今日暂无待安排任务",style=MaterialTheme.typography.bodySmall)
                    today?.chunks?.forEach{chunk->
                        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                            Column(Modifier.weight(1f)){
                                Text(chunk.title,fontWeight=FontWeight.Medium)
                                Text("${chunk.course} · ${chunk.minutes} 分钟",color=MaterialTheme.colorScheme.onSurfaceVariant,style=MaterialTheme.typography.bodySmall)
                            }
                            FilledTonalButton(enabled=!busy,onClick={
                                entries.firstOrNull{it.key==chunk.examKey}?.let{mutate(RevisionAction("progress",it,chunk.taskId,minutes=chunk.minutes,expectedDone=chunk.expectedDone))}
                            }){Text("完成 ${chunk.minutes} 分钟")}
                        }
                    }
                    if(future.isNotEmpty()){
                        TextButton(onClick={showFuture=!showFuture}){Text("后续安排 ${future.size} 天 · ${future.sumOf{it.total}} 分钟")}
                        if(showFuture)future.forEach{day->
                            Text("${day.day} · ${day.total} 分钟",fontWeight=FontWeight.Medium)
                            day.chunks.forEach{Text("${it.course} · ${it.title} · ${it.minutes} 分钟",style=MaterialTheme.typography.bodySmall)}
                        }
                    }
                    if(allocation.unallocated.isNotEmpty()){
                        Surface(shape=AppShapes.BentoCard,color=MaterialTheme.colorScheme.secondaryContainer){
                            Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
                                Text("尚未排入 ${allocation.unallocated.sumOf{it.minutes}} 分钟",fontWeight=FontWeight.SemiBold)
                                allocation.unallocated.forEach{Text("${it.course} · ${it.minutes} 分钟"+if(it.reason=="unknown-time")"（考试日期待定）" else "")}
                                Text("可调整预算或任务时长，考试当天预留30分钟准备时间。",style=MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    Text("按考试安排",style=MaterialTheme.typography.titleSmall,fontWeight=FontWeight.SemiBold)
                    Text("默认按学分建议时长，任务可以自由调整。",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                    entries.forEachIndexed{index,exam->key(exam.key){
                        RevisionExamTasks(exam,RevisionPlanner.tasks(plan,exam),index==0,busy,::mutate)
                    }}
                }
                val archived=plan.exams.keys.count{saved->entries.none{it.key==saved}}
                if(archived>0)Text("另有 $archived 门其他已保存课程的任务。",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                Text("复习计划仅保存在此账号本机，不影响教务成绩。",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun RevisionExamTasks(exam:RevisionExam,tasks:List<RevisionTask>,first:Boolean,busy:Boolean,mutate:(RevisionAction,()->Unit)->Unit){
    var open by remember{mutableStateOf(first)}
    var draft by remember{mutableStateOf("")}
    var editId by remember{mutableStateOf("")}
    var editTitle by remember{mutableStateOf("")}
    var editMinutes by remember{mutableStateOf("")}
    Surface(shape=AppShapes.BentoCard,color=MaterialTheme.colorScheme.surfaceContainer,modifier=Modifier.fillMaxWidth()){
        Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                Column(Modifier.weight(1f)){
                    Text(exam.name,fontWeight=FontWeight.SemiBold)
                    Text(exam.timeLabel+(exam.credit?.let{" · $it 学分"}.orEmpty()),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick={open=!open}){Text("${tasks.count{it.done>=it.minutes}}/${tasks.size}")}
            }
            if(open){
                Text(if(exam.assessment.isNotBlank())"考核方式：${exam.assessment}" else "教务未取得考核方式",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                tasks.forEach{task->key(task.id){
                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                        Checkbox(checked=task.done>=task.minutes,onCheckedChange={mutate(RevisionAction("checked",exam,task.id,checked=it),{})},enabled=!busy)
                        Column(Modifier.weight(1f)){
                            Text(task.title)
                            Text("${task.done} / ${task.minutes} 分钟",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        TextButton(onClick={editId=task.id;editTitle=task.title;editMinutes=task.minutes.toString()}){Text("编辑")}
                    }
                    if(editId==task.id){
                        OutlinedTextField(value=editTitle,onValueChange={editTitle=it.take(80)},label={Text("任务名称")},modifier=Modifier.fillMaxWidth())
                        OutlinedTextField(value=editMinutes,onValueChange={editMinutes=it.take(3)},label={Text("任务时长（分钟）")},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),singleLine=true,modifier=Modifier.fillMaxWidth())
                        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                            FilledTonalButton(enabled=!busy&&editTitle.isNotBlank()&&editMinutes.toIntOrNull()?.let{it in 5..720}==true,onClick={mutate(RevisionAction("edit",exam,task.id,title=editTitle,value=editMinutes.toInt()),{editId=""})}){Text("保存")}
                            TextButton(enabled=!busy,onClick={mutate(RevisionAction("delete",exam,task.id),{editId=""})}){Text("删除")}
                        }
                    }
                }}
                OutlinedTextField(value=draft,onValueChange={draft=it.take(80)},label={Text("新增复习任务")},modifier=Modifier.fillMaxWidth())
                FilledTonalButton(enabled=!busy&&draft.isNotBlank()&&tasks.size<30,onClick={mutate(RevisionAction("add",exam,title=draft),{draft=""})}){Text("添加任务")}
            }
        }
    }
}
