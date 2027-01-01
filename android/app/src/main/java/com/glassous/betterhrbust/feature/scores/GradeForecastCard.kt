package com.glassous.betterhrbust.feature.scores

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.glassous.betterhrbust.BetterHrbustApp
import com.glassous.betterhrbust.core.i18n.AppLocale
import com.glassous.betterhrbust.core.i18n.L
import com.glassous.betterhrbust.core.i18n.isEnglish
import com.glassous.betterhrbust.core.model.CurrentCourseItem
import com.glassous.betterhrbust.core.model.ScoreItem
import com.glassous.betterhrbust.core.ui.components.defaultTonalCardColor
import com.glassous.betterhrbust.core.ui.theme.AppShapes
import com.glassous.betterhrbust.core.util.GradeForecast
import com.glassous.glescompose.motion.pressClickable
import com.glassous.glescompose.sheet.FloatingBottomSheet
import com.glassous.glescompose.sheet.rememberFloatingBottomSheetState
import kotlinx.coroutines.CancellationException
import java.util.Locale

private fun forecastNumber(value:Double)=String.format(Locale.ROOT,"%.2f",value)
private fun forecastCourseLabel(course:CurrentCourseItem)=course.courseName+" · "+course.courseId

/** Uses owner-scoped read-only caches; hypothetical scores stay in this screen. */
@Composable
fun GradeForecastCard(
    modifier: Modifier = Modifier
) {
    val app=remember{BetterHrbustApp.instance}
    val prefs by app.preferencesManager.preferencesFlow.collectAsState(initial=null)
    val syncing by app.syncManager.isSyncing.collectAsState()
    val owner=prefs?.studentId.orEmpty()
    val loginAt=prefs?.lastLoginAt
    var showSheet by remember(owner,loginAt){mutableStateOf(false)}
    var courses by remember(owner,loginAt){mutableStateOf<List<CurrentCourseItem>?>(null)}
    var scores by remember(owner,loginAt){mutableStateOf<List<ScoreItem>?>(null)}
    var reading by remember(owner,loginAt){mutableStateOf(false)}
    var retry by remember(owner,loginAt){mutableIntStateOf(0)}
    LaunchedEffect(showSheet,owner,loginAt,prefs?.lastFullSyncDate,syncing,retry){
        if(!showSheet||owner.isBlank()||syncing)return@LaunchedEffect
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
        modifier=modifier.fillMaxWidth().pressClickable(pressedScale = 0.985f, onClick = { showSheet = true }),
        shape=AppShapes.BentoCard,
        colors=CardDefaults.cardColors(containerColor=defaultTonalCardColor())
    ){
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment=Alignment.CenterVertically
        ){
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(3.dp)){
                Text(L("成绩试算", "Grade Forecast"),style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.SemiBold)
                Text(L("期末要考多少？", "What do I need on the final?"),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
            }
            TextButton(onClick={showSheet=true}){
                Text(L("打开", "Open"))
                Icon(Icons.Default.ChevronRight, contentDescription = null, modifier = Modifier.size(18.dp))
            }
        }
    }

    if (showSheet) {
        FloatingBottomSheet(
            onDismissRequest = { showSheet = false },
            sheetState = rememberFloatingBottomSheetState(skipPartiallyExpanded = true),
            containerColor = defaultTonalCardColor()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(top = handleTopInset, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        L("成绩试算", "Grade Forecast"),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    TextButton(onClick = { dismiss() }) {
                        Text(L("关闭", "Close"))
                    }
                }
                if(reading||syncing){
                    Text(L("正在读取当前账号的课程和成绩…", "Loading courses and grades…"),style=MaterialTheme.typography.bodySmall)
                }else if(owner.isBlank()||courses==null){
                    Text(L("同步本学期在修课程后，即可按真实考核方式计算。", "Sync current courses to forecast with real grading weights."),style=MaterialTheme.typography.bodyMedium)
                    TextButton(onClick={retry++}){Text(L("重新读取", "Reload"))}
                }else if(courses.orEmpty().isEmpty()){
                    Text(L("本学期没有可试算的在修课程。", "No enrolled courses available to forecast."),style=MaterialTheme.typography.bodyMedium)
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
    val english=isEnglish()
    Text(AppLocale.localizedCourseProperty(course.property.ifBlank{L("课程属性待定", "Type TBD")}, english) + " · " + if(course.credit>0) forecastNumber(course.credit)+L(" 学分", " cr") else L("未取得可计入学分", "No countable credits"),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
    if(course.examWay.isNotBlank())Text(course.examWay,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
    Text(L("以下均为假设分数，成绩单不会变化。", "Hypothetical only. Your transcript is unchanged."),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
    if(parts.isEmpty()){
        Text(L("考核比例不完整或包含额外条件，可以直接填入假设总评。", "Weights incomplete. Enter a hypothetical final score directly."),style=MaterialTheme.typography.bodySmall)
        ForecastField(L("假设总评", "Hypothetical Score"),manual,{manual=it},Modifier.fillMaxWidth())
    }else{
        parts.forEach{part->
            ForecastField("${part.label} · ${forecastNumber(part.weight/100.0)}%",values[part.label].orEmpty(),{values[part.label]=it},Modifier.fillMaxWidth())
        }
        Surface(color=MaterialTheme.colorScheme.secondaryContainer,shape=AppShapes.BentoCard,modifier=Modifier.fillMaxWidth()){
            Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                Text(L("达到目标需要多少分？", "Score needed for target"),style=MaterialTheme.typography.titleSmall)
                var unknownMenu by remember{mutableStateOf(false)}
                Box{
                    OutlinedButton(onClick={unknownMenu=true}){Text(L("待反推：$unknown", "Solve for: $unknown"))}
                    DropdownMenu(expanded=unknownMenu,onDismissRequest={unknownMenu=false}){
                        parts.forEach{part->DropdownMenuItem(text={Text(part.label)},onClick={unknown=part.label;unknownMenu=false})}
                    }
                }
                ForecastField(L("目标总评", "Target Score"),target,{target=it},Modifier.fillMaxWidth())
                when(val need=result.targetNeed){
                    null->Text(L("填好目标和其余各项分数。", "Enter target and remaining component scores."),style=MaterialTheme.typography.bodySmall)
                    else->{
                        if(need>100)Text(L("即使这一项满分，也达不到目标总评。", "Target unreachable even with 100 on this part."),style=MaterialTheme.typography.bodyMedium)
                        else Text(L("$unknown 至少 ${need} 分", "Need ≥ $need on $unknown"),style=MaterialTheme.typography.headlineSmall,fontWeight=FontWeight.Bold)
                    }
                }
            }
        }
    }
    if(invalid)Text(L("请输入 0–100 之间的分数，最多两位小数。", "Enter 0–100 with up to 2 decimal places."),color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodySmall)
    if(result.total!=null){
        Surface(color=MaterialTheme.colorScheme.primaryContainer,shape=AppShapes.BentoCard,modifier=Modifier.fillMaxWidth()){
            Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                Row(horizontalArrangement=Arrangement.spacedBy(12.dp)){
                    ForecastMetric(L("试算总评", "Projected Score"),L("${forecastNumber(result.total)} 分", forecastNumber(result.total)),Modifier.weight(1f))
                    ForecastMetric(L("单科绩点", "Course GPA"),forecastNumber(result.point?:0.0),Modifier.weight(1f))
                }
                HorizontalDivider(color=MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha=0.15f))
                if(scores==null){
                    Text(L("成绩缓存尚未取得，已算出单科总评；同步成绩后可试算整体 GPA。", "Grades not cached yet. Sync grades to project overall GPA."),style=MaterialTheme.typography.bodySmall)
                }else if(result.projection.after!=null){
                    ForecastMetric(L("试算必修 GPA", "Projected Req. GPA"),forecastNumber(result.projection.after),Modifier.fillMaxWidth())
                    Text(L("已出分必修 GPA · ", "Current Req. GPA · ") + (result.projection.before?.let(::forecastNumber)?:"—"),style=MaterialTheme.typography.bodySmall)
                    if(result.projection.repeated)Text(L("已有本课程成绩，按择优规则试算，不重复累计学分。", "Existing record found; projected using best grade without double-counting credits."),style=MaterialTheme.typography.bodySmall)
                }else{
                    Text(L("该课程没有可计入的必修学分，不改变整体必修 GPA。", "No countable required credits; overall required GPA unchanged."),style=MaterialTheme.typography.bodySmall)
                }
            }
        }
    }else if(parts.isNotEmpty())Text(L("补全各项假设分数后可查看总评与单科绩点。", "Fill all parts to view projected score and GPA."),style=MaterialTheme.typography.bodySmall)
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
