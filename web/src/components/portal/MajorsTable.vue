<template>
  <div class="space-y-3.5">
    <div class="flex flex-wrap items-center gap-x-2.5 gap-y-1.5 text-[12.5px]">
      <span class="text-[var(--md-sys-color-on-surface-variant)]">{{ t('majors.totalCount', { n: summary.total }) }}</span>
      <span class="text-[var(--app-color-on-surface-muted)]">·</span>
      <span class="text-[var(--md-sys-color-on-surface-variant)]">{{ t('majors.honorsCount', { n: summary.honors }) }}</span>
      <span class="text-[var(--app-color-on-surface-muted)]">·</span>
      <span class="text-[var(--md-sys-color-on-surface-variant)]">{{ t('majors.disciplinesCount', { n: summary.disciplines }) }}</span>
    </div>

    <div class="majors-wrap">
      <table class="majors-table">
        <thead>
          <tr>
            <th class="w-[40px]">{{ t('majors.colIndex') }}</th>
            <th class="w-[84px]">{{ t('majors.colCollege') }}</th>
            <th class="w-[86px]">{{ t('majors.colCode') }}</th>
            <th class="min-w-[160px]">{{ t('majors.colName') }}</th>
            <th class="w-[100px]">{{ t('majors.colHonors') }}</th>
            <th class="w-[104px]">{{ t('majors.colCategory') }}</th>
            <th class="w-[56px]">{{ t('majors.colDiscipline') }}</th>
            <th class="w-[62px]">{{ t('majors.colApproved') }}</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="row in rows" :key="row.no">
            <td class="num">{{ row.no }}</td>
            <td
              class="college"
              :class="{ 'college-cont': !row.groupFirst, 'college-end': row.groupLast }"
            >
              <span v-if="row.groupFirst">{{ row.college }}</span>
            </td>
            <td class="code">{{ row.code }}</td>
            <td class="name">{{ row.name }}</td>
            <td class="honors">
              <span
                v-for="symbol in [...row.honors]"
                :key="symbol"
                :title="legendMap[symbol] || ''"
              >{{ symbol }}</span>
            </td>
            <td>{{ row.category }}</td>
            <td>{{ row.discipline }}</td>
            <td class="num">{{ row.year }}</td>
          </tr>
        </tbody>
        <tfoot>
          <tr>
            <td colspan="2">{{ t('majors.totalLabel') }}</td>
            <td class="num">{{ summary.total }}</td>
            <td colspan="2" class="num">{{ summary.honors }}</td>
            <td colspan="3">{{ t('majors.disciplinesCount', { n: summary.disciplines }) }}</td>
          </tr>
        </tfoot>
      </table>
    </div>

    <div class="legend">
      <p class="mb-2 text-[11.5px] text-[var(--app-color-on-surface-muted)]">{{ t('majors.legendTitle') }}</p>
      <div class="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-x-4 gap-y-1.5">
        <span
          v-for="item in HONOR_LEGEND"
          :key="item.symbol"
          class="text-[12px] leading-5 text-[var(--md-sys-color-on-surface-variant)]"
        >
          <b class="mr-1.5 text-[13px] text-[var(--md-sys-color-primary)]">{{ item.symbol }}</b>{{ item.label }}
        </span>
      </div>
    </div>
  </div>
</template>

<script setup>
import { computed } from 'vue';
import { MAJORS_2025, HONOR_LEGEND, MAJORS_SUMMARY } from '@/data/majors2025.js';
import { useI18n } from '@/composables/useI18n.js';

const { t } = useI18n();

const summary = MAJORS_SUMMARY;

const legendMap = Object.fromEntries(HONOR_LEGEND.map((item) => [item.symbol, item.label]));

/**
 * 学院列不用 rowspan：rowspan 的格子只属于首行，
 * 后续行 hover 时它不会变色，看起来像「挡住」了高亮。
 * 这里每行都渲染学院格，用透明文字 + 去边框模拟合并，
 * 这样整组行 hover 时学院格也能连续高亮。
 */
const rows = computed(() => {
  const list = [];
  let i = 0;
  while (i < MAJORS_2025.length) {
    let j = i;
    while (j + 1 < MAJORS_2025.length && MAJORS_2025[j + 1].college === MAJORS_2025[i].college) j += 1;
    for (let k = i; k <= j; k += 1) {
      list.push({
        ...MAJORS_2025[k],
        groupFirst: k === i,
        groupLast: k === j
      });
    }
    i = j + 1;
  }
  return list;
});
</script>

<style scoped>
.majors-wrap {
  overflow-x: auto;
  border: 1px solid var(--app-color-outline-hairline);
  border-radius: var(--md-sys-shape-corner-medium);
}

.majors-table {
  width: 100%;
  min-width: 788px;
  border-collapse: collapse;
  font-size: 12px;
}

.majors-table th {
  padding: 7px 6px;
  text-align: left;
  font-weight: 600;
  white-space: nowrap;
  color: var(--md-sys-color-on-surface-variant);
  background: var(--md-sys-color-surface-container-lowest);
  border-bottom: 1px solid var(--app-color-outline-hairline);
}

.majors-table td {
  padding: 5px 6px;
  vertical-align: top;
  color: var(--md-sys-color-on-surface-variant);
  border-bottom: 1px solid var(--app-color-outline-hairline);
}

.majors-table tbody tr:last-child td {
  border-bottom: 0;
}

.majors-table tbody tr:hover td {
  background: color-mix(in srgb, var(--md-sys-color-primary) 5%, transparent);
}

.majors-table .college {
  color: var(--md-sys-color-on-surface);
  font-weight: 500;
  line-height: 1.5;
}

/* 视觉合并：续行隐藏文字，组内不画行分隔线 */
.majors-table .college-cont {
  color: transparent;
}

.majors-table .college:not(.college-end) {
  border-bottom-color: transparent;
}

.majors-table .code {
  font-family: "Cascadia Code", "JetBrains Mono", ui-monospace, monospace;
  white-space: nowrap;
  color: var(--md-sys-color-on-surface);
}

.majors-table .name {
  color: var(--md-sys-color-on-surface);
}

.majors-table .num {
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
}

.majors-table .honors span {
  margin-right: 1.5px;
  color: var(--md-sys-color-primary);
  font-size: 12px;
  cursor: help;
}

.majors-table tfoot td {
  padding: 8px;
  font-weight: 600;
  color: var(--md-sys-color-on-surface);
  background: var(--md-sys-color-surface-container-low);
}

.legend {
  padding: 10px 12px;
  border-radius: var(--md-sys-shape-corner-medium);
  background: var(--md-sys-color-surface-container-low);
}

@media (prefers-reduced-motion: reduce) {
  .majors-table tbody tr:hover td {
    background: transparent;
  }
}
</style>
