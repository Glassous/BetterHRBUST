<template>
  <details class="forecast">
    <summary class="forecast-heading">
      <span class="heading-icon"><Icon name="score" customClass="w-5 h-5" /></span>
      <span class="heading-copy">
        <strong>{{ t('forecast.title') }}</strong>
        <small>{{ t('forecast.subtitle') }}</small>
      </span>
      <Icon name="chevron-down" customClass="w-5 h-5" class="heading-chevron" />
    </summary>
    <div v-if="!courses.length" class="forecast-body">
      <p class="muted">{{ t('forecast.emptyCourses') }}</p>
    </div>
    <div v-else class="forecast-body">
      <label>{{ t('forecast.selectCourse') }}
        <select v-model="selection">
          <option v-for="(item, i) in courses" :key="i" :value="i">
            {{ item.courseName }}{{ item.courseSeq ? ` · ${t('forecast.classSeq', { seq: item.courseSeq })}` : '' }}
          </option>
        </select>
      </label>
      <template v-if="course">
        <div class="course-meta">
          <span>{{ course.property ? translateCourseType(course.property) : t('forecast.unknownProp') }} · {{ Number(course.credit) > 0 ? t('course.creditsCount', { n: course.credit }) : t('forecast.unknownCredits') }}</span>
          <span>{{ t('forecast.localOnly') }}</span>
        </div>
        <template v-if="parts.length">
          <div class="section">
            <h4>{{ t('forecast.enterScoresTitle') }}</h4>
            <p class="muted">{{ t('forecast.enterScoresHint') }}</p>
            <div class="score-fields">
              <label v-for="p in parts" :key="p.label">
                <span class="field-heading"><span>{{ p.label }}</span><span class="weight">{{ p.weight / 100 }}%</span></span>
                <input v-model="values[p.label]" type="number" inputmode="decimal" min="0" max="100" step="0.01" :placeholder="t('forecast.unfilled')">
              </label>
            </div>
          </div>
          <div class="section target-grid">
            <div class="target-fields">
              <h4>{{ t('forecast.reverseTitle') }}</h4>
              <div class="inline-fields">
                <label>{{ t('forecast.targetTotal') }}<input v-model="target" type="number" inputmode="decimal" min="0" max="100" step="0.01"></label>
                <label>{{ t('forecast.solveFor') }}<select v-model="unknown"><option v-for="p in parts" :key="p.label" :value="p.label">{{ p.label }}</option></select></label>
              </div>
            </div>
            <div class="target-answer" aria-live="polite">
              <span class="target-caption">{{ unknown || t('forecast.targetScore') }}{{ targetNeed !== null && targetNeed <= 100 && targetNeed > 0 ? t('forecast.atLeastNeed') : '' }}</span>
              <strong v-if="targetNeed !== null && targetNeed <= 100 && targetNeed > 0" class="target-number">{{ targetNeed }}<small> {{ t('forecast.ptsUnit') }}</small></strong>
              <strong v-else class="target-text">{{ targetNeed > 100 ? t('forecast.unreachable') : targetNeed === 0 ? t('forecast.alreadyReached') : t('forecast.waitingInput') }}</strong>
              <span class="target-note">{{ targetLine }}</span>
            </div>
          </div>
        </template>
        <div v-else class="section">
          <h4>{{ t('forecast.manualTitle') }}</h4>
          <p v-if="course.examWay" class="muted">{{ t('forecast.examWayPrefix') }}{{ course.examWay }}</p>
          <p class="muted">{{ t('forecast.manualHint') }}</p>
          <label class="manual-field">{{ t('forecast.assumedTotal') }}
            <input v-model="manual" type="number" inputmode="decimal" min="0" max="100" step="0.01" placeholder="0–100">
          </label>
        </div>
        <p v-if="invalid" class="invalid" role="alert">{{ t('forecast.invalidScore') }}</p>
        <div v-if="total !== null" class="result" aria-live="polite">
          <div class="result-grid">
            <div class="result-item">
              <span>{{ t('forecast.estimatedTotal') }}</span>
              <strong class="result-value">{{ total }}<small> {{ t('forecast.ptsUnit') }}</small></strong>
            </div>
            <div class="result-item">
              <span>{{ t('forecast.courseGp') }}</span>
              <strong class="result-value">{{ gradePoint(total).toFixed(2) }}</strong>
            </div>
            <div v-if="projection.after !== null" class="result-item result-gpa">
              <span>{{ t('forecast.projectedGpa') }}</span>
              <strong class="result-value">{{ projection.after.toFixed(2) }}</strong>
              <small>{{ t('forecast.currentGraded', { val: projection.before === null ? '—' : projection.before.toFixed(2) }) }}</small>
            </div>
          </div>
          <p v-if="projection.after === null" class="muted">{{ t('forecast.noRequiredCredits') }}</p>
          <p v-if="projection.repeated" class="muted">{{ t('forecast.repeatedCourseNote') }}</p>
        </div>
        <p v-else-if="parts.length" class="muted">{{ t('forecast.fillAllHint') }}</p>
      </template>
    </div>
  </details>
</template>

<script setup>
import { ref, computed, watch } from 'vue';
import Icon from '@/components/icons/Icon.vue';
import { assessmentParts, manualTotal, projectGpa, targetScore, weightedTotal } from '@/services/academic/gradeForecast.js';
import { gradePoint } from '@/services/academic/stats.js';
import { useI18n } from '@/composables/useI18n.js';

const { t, translateCourseType } = useI18n();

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
const targetNeed = computed(() => targetScore(parts.value, values.value, target.value, unknown.value));
const targetLine = computed(() => {
  const n = targetNeed.value;
  if (n === null) return t('forecast.hintEmpty');
  if (n > 100) return t('forecast.hintUnreachable');
  if (n === 0) return t('forecast.hintZero', { item: unknown.value });
  return t('forecast.hintRounded', { target: target.value });
});
</script>

<style scoped>
.forecast { border: 1px solid var(--md-sys-color-outline-variant); border-radius: var(--md-sys-shape-corner-extra-large); background: var(--md-sys-color-surface-container-low); min-width: 0; }
.forecast-heading { display: flex; align-items: center; gap: .85rem; min-height: 4.5rem; padding: 1rem; cursor: pointer; list-style: none; border-radius: inherit; }
.forecast-heading::-webkit-details-marker { display: none; }
.heading-icon { width: 2.5rem; height: 2.5rem; flex: 0 0 auto; display: grid; place-items: center; border-radius: var(--md-sys-shape-corner-large); background: var(--md-sys-color-secondary-container); color: var(--md-sys-color-on-secondary-container); }
.heading-copy { min-width: 0; flex: 1; display: grid; gap: .125rem; }
.heading-copy strong { font-size: 1rem; }
.heading-copy small, .muted, .course-meta { color: var(--md-sys-color-on-surface-variant); font-size: .8125rem; line-height: 1.5; }
.heading-chevron { flex: 0 0 auto; color: var(--md-sys-color-on-surface-variant); transition: transform .2s ease; }
details[open] .heading-chevron { transform: rotate(180deg); }
.forecast-body { padding: 0 1rem 1rem; display: grid; gap: .9rem; font-size: .875rem; min-width: 0; }
.forecast label { display: grid; gap: .4rem; min-width: 0; font-weight: 500; }
.forecast input, .forecast select { min-height: 2.75rem; width: 100%; min-width: 0; padding: .5rem .75rem; border: 1px solid var(--md-sys-color-outline); border-radius: .6rem; background: var(--md-sys-color-surface); color: var(--md-sys-color-on-surface); font-size: 1rem; font-weight: 500; font-variant-numeric: tabular-nums; }
.forecast input { appearance: textfield; }
.forecast input::-webkit-inner-spin-button, .forecast input::-webkit-outer-spin-button { -webkit-appearance: none; margin: 0; }
.forecast :focus-visible { outline: 2px solid var(--md-sys-color-primary); outline-offset: 2px; }
.course-meta { display: flex; flex-wrap: wrap; justify-content: space-between; gap: .25rem .75rem; }
.section { display: grid; gap: .65rem; padding-top: .9rem; border-top: 1px solid var(--md-sys-color-outline-variant); }
.section h4 { font-size: .9375rem; font-weight: 600; }
.score-fields, .inline-fields { display: grid; gap: .75rem; grid-template-columns: repeat(auto-fit, minmax(min(100%, 8rem), 1fr)); }
.score-fields { grid-template-columns: repeat(auto-fit, minmax(min(100%, 5.5rem), 1fr)); }
.field-heading { display: flex; align-items: baseline; justify-content: space-between; flex-wrap: wrap; gap: .125rem .4rem; }
.weight { font-size: .8125rem; color: var(--md-sys-color-on-surface-variant); font-variant-numeric: tabular-nums; }
.target-grid { grid-template-columns: repeat(auto-fit, minmax(min(100%, 17rem), 1fr)); align-items: stretch; }
.target-fields { display: grid; gap: .65rem; align-content: start; }
.target-answer { display: grid; align-content: center; gap: .25rem; border-radius: var(--md-sys-shape-corner-large); padding: .8rem 1rem; background: var(--md-sys-color-primary-container); color: var(--md-sys-color-on-primary-container); }
.target-caption, .target-note { font-size: .8125rem; line-height: 1.45; }
.target-caption { font-weight: 600; }
.target-number { font-size: 2rem; line-height: 1.12; font-variant-numeric: tabular-nums; }
.target-number small, .result-value small { font-size: .875rem; font-weight: 500; }
.target-text { font-size: 1.25rem; line-height: 1.35; }
.manual-field { max-width: 18rem; }
.result { background: var(--md-sys-color-surface-container); border-radius: var(--md-sys-shape-corner-large); padding: .85rem 1rem; display: grid; gap: .6rem; font-variant-numeric: tabular-nums; }
.result-grid { display: grid; gap: .75rem; grid-template-columns: repeat(auto-fit, minmax(min(100%, 5.25rem), 1fr)); }
.result-item { display: grid; gap: .2rem; align-content: start; min-width: 0; }
.result-item span, .result-item > small { font-size: .8125rem; color: var(--md-sys-color-on-surface-variant); }
.result-value { font-size: 1.5rem; font-weight: 650; overflow-wrap: anywhere; line-height: 1.2; }
.result-gpa { color: var(--md-sys-color-primary); }
.invalid { color: var(--md-sys-color-error); }
@media (prefers-reduced-motion: reduce) { .heading-chevron { transition: none; } }
</style>
