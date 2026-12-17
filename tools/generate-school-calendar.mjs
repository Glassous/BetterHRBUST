import { readFileSync, writeFileSync } from 'node:fs';

const data = JSON.parse(readFileSync(new URL('../shared/school-calendar.json', import.meta.url), 'utf8'));
const kotlinString = value => '"' + value.replace(/["\\$\u0000-\u001f]/g, char =>
    char < ' ' ? '\\u' + char.charCodeAt(0).toString(16).padStart(4, '0') : '\\' + char
) + '"';
const rows = data.semesters.map(s =>
    `        SchoolCalendar.Semester(${kotlinString(s.label)}, LocalDate.parse(${kotlinString(s.startDate)}), LocalDate.parse(${kotlinString(s.teachingEndDate)}), LocalDate.parse(${kotlinString(s.periodEndDate)}), ${s.teachingWeeks})`
).join(',\n');
const source = `package com.glassous.betterhrbust.core.util

import java.time.LocalDate

/** 由 shared/school-calendar.json 生成；请勿手动编辑。 */
internal object SchoolCalendarData {
    const val SOURCE = ${kotlinString(data.sourceUrl)}
    val semesters: List<SchoolCalendar.Semester> = listOf(
${rows}
    )
}
`;

const target = new URL('../android/app/src/main/java/com/glassous/betterhrbust/core/util/SchoolCalendarData.kt', import.meta.url);
if (process.argv.includes('--check')) {
    if (readFileSync(target, 'utf8').replace(/\r\n/g, '\n') !== source) {
        throw new Error('Android 校历与共享数据不同步，请运行 node tools/generate-school-calendar.mjs');
    }
} else {
    writeFileSync(target, source);
}
