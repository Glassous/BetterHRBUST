import SwiftUI

struct GradeForecastCard: View {
    @EnvironmentObject private var app: AppState
    @State private var expanded=false

    var body: some View {
        let owner=GradeForecastSource.account(app.username)
        let valid = app.isLoggedIn && !owner.isEmpty && GradeForecastSource.account(app.profile.studentNumber)==owner
        let verified = app.gradeForecastIdentity.flatMap {
            $0.matches(owner: owner, realm: app.gradeForecastRealm, studentID: app.studentId) ? $0 : nil
        }
        let source = valid ? verified.flatMap { identity in
            app.gradeForecastSource.flatMap { $0.belongs(to: identity) ? $0 : nil }
        } : nil
        let courses = app.isDemoMode && valid ? app.courses : source?.currentCourses(year:app.year,term:app.term)
        let scores = app.isDemoMode && valid ? app.scores : source?.scores
        GlassCard(padding:16){
            VStack(alignment:.leading,spacing:14){
                Button {
                    withAnimation(.easeInOut(duration:0.18)){expanded.toggle()}
                } label:{
                    HStack(spacing:10){
                        IconTile(systemImage:"function",tint:AppTheme.brand,size:36)
                        VStack(alignment:.leading,spacing:3){
                            Text("成绩试算").font(.headline).foregroundStyle(.primary)
                            Text("期末要考多少？").font(.caption).foregroundStyle(.secondary)
                        }
                        Spacer(minLength:0)
                        Image(systemName:expanded ? "chevron.up":"chevron.down")
                            .font(.caption.weight(.semibold)).foregroundStyle(.tertiary)
                    }.contentShape(Rectangle())
                }.buttonStyle(.plain).accessibilityValue(expanded ? "已展开":"已折叠")

                if expanded {
                    if let courses,!courses.isEmpty {
                        ForecastForm(courses:courses,scores:scores,courseUpdatedAt:source?.courseSyncedAt,scoreUpdatedAt:source?.scoreSyncedAt)
                            .id(owner + ":" + app.gradeForecastRealm + ":" + app.studentId + ":" + (GradeForecastSource.termKey(year:app.year,term:app.term) ?? "unknown"))
                    }else{
                        Text(app.isSyncing ? "正在同步当前账号的课程…" : "同步当前账号的本学期在修课程后，即可按真实考核方式试算。")
                            .font(.subheadline).foregroundStyle(.secondary)
                    }
                }
            }
        }
    }
}

private struct ForecastForm: View {
    let courses:[CurrentCourseItem]
    let scores:[ScoreItem]?
    let courseUpdatedAt:Date?
    let scoreUpdatedAt:Date?
    @State private var selected=0
    @State private var values:[String:String]=[:]
    @State private var manual=""
    @State private var target="80"
    @State private var unknown=""

    private var course:CurrentCourseItem?{courses.indices.contains(selected) ? courses[selected] : courses.first}
    private var parts:[ForecastPart]{GradeForecast.assessmentParts(course?.examWay)}

    var body: some View {
        if let course {
            let result=GradeForecast.calculate(scores ?? [],course:course,values:values,manual:manual,target:target,unknown:unknown)
            let invalid=(parts.isEmpty ? [manual] : Array(values.values)+[target]).contains{!$0.isEmpty&&GradeForecast.hundredths($0)==nil}
            VStack(alignment:.leading,spacing:12){
                Picker("本学期课程",selection:$selected){
                    ForEach(Array(courses.enumerated()),id:\.offset){index,item in
                        Text(item.courseName+" · "+item.courseId).tag(index)
                    }
                }.pickerStyle(.menu)
                Text((course.property.isEmpty ? "课程属性待定":course.property) + " · " + (course.credit>0 ? course.credit.formatted()+" 学分" : "未取得可计入学分"))
                    .font(.caption).foregroundStyle(.secondary)
                if !course.examWay.isEmpty{Text(course.examWay).font(.caption).foregroundStyle(.secondary)}
                if let courseUpdatedAt {
                    Text("课程同步于 "+courseUpdatedAt.formatted(date:.abbreviated,time:.shortened)).font(.caption2).foregroundStyle(.secondary)
                }
                Text("以下均为假设分数，成绩单不会变化。").font(.caption).foregroundStyle(.secondary)
                if parts.isEmpty {
                    Text("考核比例不完整或包含额外条件，可直接填入假设总评。").font(.subheadline).foregroundStyle(.secondary)
                    field("假设总评",value:$manual)
                } else {
                    ForEach(parts,id:\.label){part in
                        field(part.label + " · " + String(format:"%.2f%%",Double(part.weight)/100),value:Binding(
                            get:{values[part.label] ?? ""},set:{values[part.label]=$0}
                        ))
                    }
                    VStack(alignment:.leading,spacing:8){
                        Text("达到目标需要多少分？").font(.subheadline.weight(.semibold))
                        Picker("待反推项目",selection:$unknown){
                            ForEach(parts,id:\.label){part in Text(part.label).tag(part.label)}
                        }.pickerStyle(.menu)
                        field("目标总评",value:$target)
                        if let need=result.targetNeed {
                            if need>100 {
                                Text("即使这一项满分，也达不到目标总评。").font(.subheadline)
                            }else{
                                Text("\(unknown) 至少 \(need) 分").font(.title2.weight(.semibold)).monospacedDigit()
                            }
                        }else{
                            Text("填好目标和其余各项分数。").font(.caption).foregroundStyle(.secondary)
                        }
                    }
                    .frame(maxWidth:.infinity,alignment:.leading)
                    .padding(12)
                    .background(Color(.secondarySystemGroupedBackground),in:RoundedRectangle(cornerRadius:12))
                }
                if invalid { Text("请输入 0–100 之间的分数，最多两位小数。").font(.caption).foregroundStyle(.red) }
                if let total=result.total,let point=result.point {
                    VStack(alignment:.leading,spacing:10){
                        HStack(alignment:.top,spacing:10){
                            metric("试算总评",String(format:"%.2f 分",total))
                            metric("单科绩点",String(format:"%.2f",point))
                        }
                        Divider()
                        if scores==nil {
                            Text("尚未取得当前账号成绩，可先试算单科总评。同步成绩后可试算整体 GPA。").font(.caption).foregroundStyle(.secondary)
                        }else if let after=result.projection.after {
                            metric("试算必修 GPA",String(format:"%.2f",after))
                            Text("已出分必修 GPA · "+(result.projection.before.map{String(format:"%.2f",$0)} ?? "—"))
                                .font(.caption).foregroundStyle(.secondary)
                            if let scoreUpdatedAt {
                                Text("真实成绩同步于 "+scoreUpdatedAt.formatted(date:.abbreviated,time:.shortened)).font(.caption2).foregroundStyle(.secondary)
                            }
                            if result.projection.repeated{Text("已有本课程成绩，按择优规则试算，不重复累计学分。").font(.caption).foregroundStyle(.secondary)}
                        }else{
                            Text("该课程没有可计入的必修学分，不改变整体必修 GPA。").font(.caption).foregroundStyle(.secondary)
                        }
                    }
                    .padding(12).frame(maxWidth:.infinity,alignment:.leading)
                    .background(AppTheme.brand.opacity(0.09),in:RoundedRectangle(cornerRadius:12))
                }else if !parts.isEmpty{
                    Text("补全各项假设分数后可查看总评与单科绩点。").font(.caption).foregroundStyle(.secondary)
                }
            }
            .onAppear{reset()}
            .onChange(of:selected){_,_ in reset()}
            .onChange(of:courses){_,_ in
                if !courses.indices.contains(selected){selected=0}
                reset()
            }
        }
    }

    private func reset(){
        values=[:];manual="";target="80"
        unknown=(parts.first{ $0.label.contains("期末") || $0.label.contains("卷面") } ?? parts.last)?.label ?? ""
    }

    private func field(_ label:String,value:Binding<String>)->some View {
        HStack(spacing:12){
            Text(label).font(.subheadline)
            Spacer(minLength:0)
            TextField("0–100",text:value)
                .keyboardType(.decimalPad).multilineTextAlignment(.trailing).monospacedDigit()
                .textFieldStyle(.roundedBorder).frame(maxWidth:110)
                .accessibilityLabel(label)
        }
    }
    private func metric(_ label:String,_ value:String)->some View {
        VStack(alignment:.leading,spacing:4){
            Text(label).font(.caption).foregroundStyle(.secondary)
            Text(value).font(.title3.weight(.semibold)).monospacedDigit()
        }.frame(maxWidth:.infinity,alignment:.leading).accessibilityElement(children:.combine)
    }
}
