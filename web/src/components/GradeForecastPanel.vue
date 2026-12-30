<template>
  <details class="forecast rounded-[var(--md-sys-shape-corner-large)] border border-[var(--md-sys-color-outline-variant)] p-4">
    <summary class="cursor-pointer font-semibold">成绩试算 <span class="ml-2 text-sm font-normal">期末要考多少？</span></summary>
    <p v-if="!courses.length" class="mt-3 text-sm">还没有本学期的在修课程，先同步课程再来试算。</p>
    <div v-else class="mt-4 space-y-4 text-sm">
      <label>本学期课程
        <select v-model="selection">
          <option v-for="(item, i) in courses" :key="i" :value="i">
            {{ item.courseName }}{{ item.courseSeq ? ' · ' + item.courseSeq + ' 班' : '' }}
          </option>
        </select>
      </label>
      <template v-if="course">
        <p class="sub">只试算，不改成绩单。填写百分制分数，空白表示未知。</p>
        <p v-if="course.examWay" class="sub">教务考核方式：{{ course.examWay }}</p>
        <template v-if="parts.length">
          <div class="fields">
            <label v-for="p in parts" :key="p.label">{{ p.label }}（{{ p.weight / 100 }}%）
              <input v-model="values[p.label]" type="number" inputmode="decimal" min="0" max="100" step="0.01" placeholder="未填">
            </label>
          </div>
          <div class="fields">
            <label>目标总评<input v-model="target" type="number" inputmode="decimal" min="0" max="100" step="0.01"></label>
            <label>反推哪一项<select v-model="unknown"><option v-for="p in parts" :key="p.label" :value="p.label">{{ p.label }}</option></select></label>
          </div>
          <p aria-live="polite">{{ targetLine }}</p>
        </template>
        <label v-else>假设总评
          <input v-model="manual" type="number" inputmode="decimal" min="0" max="100" step="0.01" placeholder="0–100">
          <small class="sub">没有可直接计算的完整占比，可填预估总评看绩点变化。</small>
        </label>
        <p v-if="invalid" role="alert">分数须在 0 到 100 之间，最多两位小数。</p>
        <div v-if="total !== null" class="result space-y-1" aria-live="polite">
          <p><strong>试算总评 {{ total }} 分</strong> · 单科绩点 {{ gradePoint(total).toFixed(2) }}</p>
          <p v-if="projection.after !== null">必修 GPA：已出分 {{ projection.before === null ? '—' : projection.before.toFixed(2) }} → 试算 {{ projection.after.toFixed(2) }}</p>
          <p v-else class="sub">该课没有可计入的必修学分，未试算整体 GPA。</p>
          <p v-if="projection.repeated" class="sub">成绩单已有这门课，按成绩页的择优规则计算，学分不重复累加。</p>
        </div>
      </template>
    </div>
  </details>
</template>

<script setup>
import { ref, computed, watch } from 'vue';
import { assessmentParts, manualTotal, projectGpa, targetScore, weightedTotal } from '@/services/academic/gradeForecast.js';
import { gradePoint } from '@/services/academic/stats.js';

const props = defineProps({ courses: { type: Array, required: true }, scores: { type: Array, required: true } });
const selection = ref(0), values = ref({}), target = ref(80), unknown = ref(''), manual = ref('');
const course = computed(() => props.courses[selection.value]);
const parts = computed(() => assessmentParts(course.value?.examWay));
watch(() => props.courses, () => { selection.value = 0; });
watch(course, () => {
  values.value = {}; manual.value = ''; target.value = 80;
  unknown.value = (parts.value.find(p => /期末|卷面/.test(p.label)) || parts.value.at(-1))?.label || '';
}, { immediate: true });
const invalid = computed(() => (parts.value.length ? [target.value, ...Object.values(values.value)] : [manual.value])
  .some(v => v !== '' && manualTotal(v) === null));
const total = computed(() => parts.value.length ? weightedTotal(parts.value, values.value) : manualTotal(manual.value));
const projection = computed(() => projectGpa(props.scores, course.value, total.value));
const targetLine = computed(() => {
  const n = targetScore(parts.value, values.value, target.value, unknown.value);
  if (n === null) return '填好目标和其余各项，就能反推所需分数。';
  if (n > 100) return unknown.value + '考满分也到不了这个目标。';
  if (n === 0) return '按这些占比，' + unknown.value + '即使得 0 分也能达到目标总评。';
  return '按整数分计算，' + unknown.value + '至少要考 ' + n + ' 分。';
});
</script>

<style scoped>
.forecast label { display: grid; gap: .35rem; min-width: 0; }
.fields { display: grid; gap: .75rem; grid-template-columns: repeat(auto-fit, minmax(min(100%, 9rem), 1fr)); }
.forecast input, .forecast select { min-height: 2.75rem; max-width: 100%; border: 1px solid var(--md-sys-color-outline); padding: .5rem .65rem; border-radius: .6rem; background: var(--md-sys-color-surface); color: var(--md-sys-color-on-surface); }
.forecast :focus-visible { outline: 2px solid var(--md-sys-color-primary); outline-offset: 2px; }
.sub { color: var(--md-sys-color-on-surface-variant); }
.result { padding: .8rem 1rem; background: var(--md-sys-color-surface-container); border-radius: .7rem; font-variant-numeric: tabular-nums; }
</style>
