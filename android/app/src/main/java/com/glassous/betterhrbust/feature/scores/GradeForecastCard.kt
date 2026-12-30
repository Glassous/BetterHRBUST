package com.glassous.betterhrbust.feature.scores

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.glassous.betterhrbust.BetterHrbustApp
import com.glassous.betterhrbust.core.model.CurrentCourseItem
import com.glassous.betterhrbust.core.model.ScoreItem
import com.glassous.betterhrbust.core.ui.components.defaultTonalCardColor
import com.glassous.betterhrbust.core.ui.theme.AppShapes
import com.glassous.betterhrbust.core.util.GradeForecast
import kotlinx.coroutines.CancellationException
import java.util.Locale

private fun forecastNumber(value:Double)=String.format(Locale.ROOT,"%.2f",value)
private fun forecastCourseLabel(course:CurrentCourseItem)=course.courseName+" · "+course.courseId

/** Uses owner-scoped read-only caches; hypothetical scores stay in this screen. */
@Composable
fun GradeForecastCard() {
    val app=remember{BetterHrbustApp.instance}
    val prefs by app.preferencesManager.preferencesFlow.collectAsState(initial=null)
    val syncing by app.syncManager.isSyncing.collectAsState()
    val owner=prefs?.studentId.orEmpty()
    val loginAt=prefs?.lastLoginAt
    var expanded by remember(owner,loginAt){mutableStateOf(false)}
    var courses by remember(owner,loginAt){mutableStateOf<List<CurrentCourseItem>?>(null)}
    var scores by remember(owner,loginAt){mutableStateOf<List<ScoreItem>?>(null)}
    var reading by remember(owner,loginAt){mutableStateOf(false)}
    var retry by remember(owner,loginAt){mutableIntStateOf(0)}
    LaunchedEffect(expanded,owner,loginAt,prefs?.lastFullSyncDate,syncing,retry){
        if(!expanded||owner.isBlank()||syncing)return@LaunchedEffect
        reading=true
        try{
            try{courses=app.academicRepository.getCachedCurrentCoursesOnce(owner)}
            catch(cancelled:CancellationException){throw cancelled}
            catch(_:Exception){courses=null}
            try{scores=app.academicRepository.getCachedScoresOnce(owner)?.scores}
            catch(cancelled:CancellationException){throw cancelled}
            catch(_:Exception){scores=null}
        }finally{reading=false}
    }

    Card(
        modifier=Modifier.fillMaxWidth(),shape=AppShapes.BentoCard,
        colors=CardDefaults.cardColors(containerColor=defaultTonalCardColor())
    ){
        Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(3.dp)){
                    Text("成绩试算",style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.SemiBold)
                    Text("期末要考多少？",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick={expanded=!expanded}){Text(if(expanded)"收起" else "打开")}
            }
            if(expanded){
                if(reading||syncing){
                    Text("正在读取当前账号的课程和成绩…",style=MaterialTheme.typography.bodySmall)
                }else if(owner.isBlank()||courses==null){
                    Text("同步本学期在修课程后，即可按真实考核方式计算。",style=MaterialTheme.typography.bodyMedium)
                    TextButton(onClick={retry++}){Text("重新读取")}
                }else if(courses.orEmpty().isEmpty()){
                    Text("本学期没有可试算的在修课程。",style=MaterialTheme.typography.bodyMedium)
                }else{
                    key(owner,loginAt,courses){GradeForecastForm(courses.orEmpty(),scores)}
                }
            }
        }
    }
}

@Composable
private fun GradeForecastForm(courses:List<CurrentCourseItem>,scores:List<ScoreItem>?){
    var selected by remember(courses){mutableIntStateOf(0)}
    var menu by remember{mutableStateOf(false)}
    val course=courses.getOrNull(selected)?:return
    val parts=remember(course){GradeForecast.assessmentParts(course.examWay)}
    var unknown by remember(course){mutableStateOf((parts.firstOrNull{it.label.contains("期末")||it.label.contains("卷面")}?:parts.lastOrNull())?.label.orEmpty())}
    var target by remember(course){mutableStateOf("80")}
    var manual by remember(course){mutableStateOf("")}
    val values=remember(course){mutableStateMapOf<String,String>()}
    val result=GradeForecast.calculate(scores.orEmpty(),course,values.toMap(),manual,target,unknown)
    val invalid=(if(parts.isEmpty())listOf(manual) else values.values.toList()+target).any{it.isNotEmpty()&&GradeForecast.hundredths(it)==null}
    Box(Modifier.fillMaxWidth()){
        OutlinedButton(onClick={menu=true},modifier=Modifier.fillMaxWidth()){Text(forecastCourseLabel(course))}
        DropdownMenu(expanded=menu,onDismissRequest={menu=false}){
            courses.forEachIndexed{index,item->DropdownMenuItem(text={Text(forecastCourseLabel(item))},onClick={selected=index;menu=false})}
        }
    }
    Text(course.property.ifBlank{"课程属性待定"} + " · " + if(course.credit>0) forecastNumber(course.credit)+" 学分" else "未取得可计入学分",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
    if(course.examWay.isNotBlank())Text(course.examWay,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
    Text("以下均为假设分数，成绩单不会变化。",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
    if(parts.isEmpty()){
        Text("考核比例不完整或包含额外条件，可以直接填入假设总评。",style=MaterialTheme.typography.bodySmall)
        ForecastField("假设总评",manual,{manual=it},Modifier.fillMaxWidth())
    }else{
        parts.forEach{part->
            ForecastField("${part.label} · ${forecastNumber(part.weight/100.0)}%",values[part.label].orEmpty(),{values[part.label]=it},Modifier.fillMaxWidth())
        }
        Surface(color=MaterialTheme.colorScheme.secondaryContainer,shape=AppShapes.BentoCard,modifier=Modifier.fillMaxWidth()){
            Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                Text("达到目标需要多少分？",style=MaterialTheme.typography.titleSmall)
                var unknownMenu by remember{mutableStateOf(false)}
                Box{
                    OutlinedButton(onClick={unknownMenu=true}){Text("待反推：$unknown")}
                    DropdownMenu(expanded=unknownMenu,onDismissRequest={unknownMenu=false}){
                        parts.forEach{part->DropdownMenuItem(text={Text(part.label)},onClick={unknown=part.label;unknownMenu=false})}
                    }
                }
                ForecastField("目标总评",target,{target=it},Modifier.fillMaxWidth())
                when(val need=result.targetNeed){
                    null->Text("填好目标和其余各项分数。",style=MaterialTheme.typography.bodySmall)
                    else->{
                        if(need>100)Text("即使这一项满分，也达不到目标总评。",style=MaterialTheme.typography.bodyMedium)
                        else Text("$unknown 至少 ${need} 分",style=MaterialTheme.typography.headlineSmall,fontWeight=FontWeight.Bold)
                    }
                }
            }
        }
    }
    if(invalid)Text("请输入 0–100 之间的分数，最多两位小数。",color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodySmall)
    if(result.total!=null){
        Surface(color=MaterialTheme.colorScheme.primaryContainer,shape=AppShapes.BentoCard,modifier=Modifier.fillMaxWidth()){
            Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                Row(horizontalArrangement=Arrangement.spacedBy(12.dp)){
                    ForecastMetric("试算总评","${forecastNumber(result.total)} 分",Modifier.weight(1f))
                    ForecastMetric("单科绩点",forecastNumber(result.point?:0.0),Modifier.weight(1f))
                }
                HorizontalDivider(color=MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha=0.15f))
                if(scores==null){
                    Text("成绩缓存尚未取得，已算出单科总评；同步成绩后可试算整体 GPA。",style=MaterialTheme.typography.bodySmall)
                }else if(result.projection.after!=null){
                    ForecastMetric("试算必修 GPA",forecastNumber(result.projection.after),Modifier.fillMaxWidth())
                    Text("已出分必修 GPA · ${result.projection.before?.let(::forecastNumber)?:"—"}",style=MaterialTheme.typography.bodySmall)
                    if(result.projection.repeated)Text("已有本课程成绩，按择优规则试算，不重复累计学分。",style=MaterialTheme.typography.bodySmall)
                }else{
                    Text("该课程没有可计入的必修学分，不改变整体必修 GPA。",style=MaterialTheme.typography.bodySmall)
                }
            }
        }
    }else if(parts.isNotEmpty())Text("补全各项假设分数后可查看总评与单科绩点。",style=MaterialTheme.typography.bodySmall)
}

@Composable
private fun ForecastField(label:String,value:String,onChange:(String)->Unit,modifier:Modifier){
    OutlinedTextField(
        value=value,onValueChange={onChange(it.take(6))},label={Text(label)},singleLine=true,
        keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal),
        isError=value.isNotEmpty()&&GradeForecast.hundredths(value)==null,modifier=modifier
    )
}

@Composable
private fun ForecastMetric(label:String,value:String,modifier:Modifier){
    Column(modifier,verticalArrangement=Arrangement.spacedBy(3.dp)){
        Text(label,style=MaterialTheme.typography.labelMedium)
        Text(value,style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold)
    }
}
