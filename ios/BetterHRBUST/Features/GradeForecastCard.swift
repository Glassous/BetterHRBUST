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
                            Text(L10n.t("成绩试算", "Grade Forecast")).font(.headline).foregroundStyle(.primary)
                            Text(L10n.t("期末要考多少？", "What do I need on the final?")).font(.caption).foregroundStyle(.secondary)
                        }
                        Spacer(minLength:0)
                        Image(systemName:expanded ? "chevron.up":"chevron.down")
                            .font(.caption.weight(.semibold)).foregroundStyle(.tertiary)
                    }.contentShape(Rectangle())
                }.buttonStyle(.plain).accessibilityValue(expanded ? L10n.t("已展开", "Expanded") : L10n.t("已折叠", "Collapsed"))

                if expanded {
                    if let courses,!courses.isEmpty {
                        ForecastForm(courses:courses,scores:scores,courseUpdatedAt:source?.courseSyncedAt,scoreUpdatedAt:source?.scoreSyncedAt)
                            .id(owner + ":" + app.gradeForecastRealm + ":" + app.studentId + ":" + (GradeForecastSource.termKey(year:app.year,term:app.term) ?? "unknown"))
                    }else{
                        Text(app.isSyncing ? L10n.t("正在同步当前账号的课程…", "Syncing courses for this account…") : L10n.t("同步当前账号的本学期在修课程后，即可按真实考核方式试算。", "Sync this term's enrolled courses to forecast grades using official weights."))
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
                Picker(L10n.t("本学期课程", "This Term's Courses"),selection:$selected){
                    ForEach(Array(courses.enumerated()),id:\.offset){index,item in
                        Text(item.courseName+" · "+item.courseId).tag(index)
                    }
                }.pickerStyle(.menu)
                Text((course.property.isEmpty ? L10n.t("课程属性待定", "Property TBD") : L10n.mapCourseProperty(course.property)) + " · " + (course.credit>0 ? L10n.creditsLabel(course.credit) : L10n.t("未取得可计入学分", "No countable credits")))
                    .font(.caption).foregroundStyle(.secondary)
                if !course.examWay.isEmpty{Text(course.examWay).font(.caption).foregroundStyle(.secondary)}
                if let courseUpdatedAt {
                    Text(L10n.isEnglish ? "Courses synced at \(L10n.dateTimeShort(courseUpdatedAt))" : "课程同步于 "+courseUpdatedAt.formatted(date:.abbreviated,time:.shortened)).font(.caption2).foregroundStyle(.secondary)
                }
                Text(L10n.t("以下均为假设分数，成绩单不会变化。", "All values below are hypothetical and do not affect your transcript.")).font(.caption).foregroundStyle(.secondary)
                if parts.isEmpty {
                    Text(L10n.t("考核比例不完整或包含额外条件，可直接填入假设总评。", "Grading weights are incomplete or have extra rules; enter a hypothetical overall score directly.")).font(.subheadline).foregroundStyle(.secondary)
                    field(L10n.t("假设总评", "Hypothetical Score"),value:$manual)
                } else {
                    ForEach(parts,id:\.label){part in
                        field(part.label + " · " + String(format:"%.2f%%",Double(part.weight)/100),value:Binding(
                            get:{values[part.label] ?? ""},set:{values[part.label]=$0}
                        ))
                    }
                    VStack(alignment:.leading,spacing:8){
                        Text(L10n.t("达到目标需要多少分？", "Score Needed to Reach Target")).font(.subheadline.weight(.semibold))
                        Picker(L10n.t("待反推项目", "Component to Solve"),selection:$unknown){
                            ForEach(parts,id:\.label){part in Text(part.label).tag(part.label)}
                        }.pickerStyle(.menu)
                        field(L10n.t("目标总评", "Target Score"),value:$target)
                        if let need=result.targetNeed {
                            if need>100 {
                                Text(L10n.t("即使这一项满分，也达不到目标总评。", "Even a perfect score here cannot reach the target.")).font(.subheadline)
                            }else{
                                Text(L10n.isEnglish ? "\(unknown): at least \(need)" : "\(unknown) 至少 \(need) 分").font(.title2.weight(.semibold)).monospacedDigit()
                            }
                        }else{
                            Text(L10n.t("填好目标和其余各项分数。", "Enter your target and the other component scores.")).font(.caption).foregroundStyle(.secondary)
                        }
                    }
                    .frame(maxWidth:.infinity,alignment:.leading)
                    .padding(12)
                    .background(Color(.secondarySystemGroupedBackground),in:RoundedRectangle(cornerRadius:12))
                }
                if invalid { Text(L10n.t("请输入 0–100 之间的分数，最多两位小数。", "Enter a score between 0 and 100 (up to 2 decimals).")).font(.caption).foregroundStyle(.red) }
                if let total=result.total,let point=result.point {
                    VStack(alignment:.leading,spacing:10){
                        HStack(alignment:.top,spacing:10){
                            metric(L10n.t("试算总评", "Projected Score"), L10n.isEnglish ? String(format:"%.2f",total) : String(format:"%.2f 分",total))
                            metric(L10n.t("单科绩点", "Course GPA"),String(format:"%.2f",point))
                        }
                        Divider()
                        if scores==nil {
                            Text(L10n.t("尚未取得当前账号成绩，可先试算单科总评。同步成绩后可试算整体 GPA。", "Grades not synced yet. Sync your grades to project overall GPA.")).font(.caption).foregroundStyle(.secondary)
                        }else if let after=result.projection.after {
                            metric(L10n.t("试算必修 GPA", "Projected Required GPA"),String(format:"%.2f",after))
                            Text(L10n.t("已出分必修 GPA · ", "Current Required GPA · ")+(result.projection.before.map{String(format:"%.2f",$0)} ?? "—"))
                                .font(.caption).foregroundStyle(.secondary)
                            if let scoreUpdatedAt {
                                Text(L10n.isEnglish ? "Actual grades synced at \(L10n.dateTimeShort(scoreUpdatedAt))" : "真实成绩同步于 "+scoreUpdatedAt.formatted(date:.abbreviated,time:.shortened)).font(.caption2).foregroundStyle(.secondary)
                            }
                            if result.projection.repeated{Text(L10n.t("已有本课程成绩，按择优规则试算，不重复累计学分。", "Existing grade found; calculated using best-grade policy without duplicating credits.")).font(.caption).foregroundStyle(.secondary)}
                        }else{
                            Text(L10n.t("该课程没有可计入的必修学分，不改变整体必修 GPA。", "This course carries no countable required credits and does not affect required GPA.")).font(.caption).foregroundStyle(.secondary)
                        }
                    }
                    .padding(12).frame(maxWidth:.infinity,alignment:.leading)
                    .background(AppTheme.brand.opacity(0.09),in:RoundedRectangle(cornerRadius:12))
                }else if !parts.isEmpty{
                    Text(L10n.t("补全各项假设分数后可查看总评与单科绩点。", "Fill in all hypothetical scores to view the projected score and course GPA.")).font(.caption).foregroundStyle(.secondary)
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
