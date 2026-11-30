<template>
  <div class="space-y-3.5">
    <div class="flex flex-wrap items-center gap-x-2.5 gap-y-1.5 text-[12.5px]">
      <span class="text-[var(--ink-secondary)]">共 {{ summary.total }} 个专业</span>
      <span class="text-[var(--ink-muted)]">·</span>
      <span class="text-[var(--ink-secondary)]">{{ summary.honors }} 个专业建设成果</span>
      <span class="text-[var(--ink-muted)]">·</span>
      <span class="text-[var(--ink-secondary)]">{{ summary.disciplines }} 个学科门类</span>
    </div>

    <div class="majors-wrap">
      <table class="majors-table">
        <thead>
          <tr>
            <th class="w-[40px]">序号</th>
            <th class="w-[84px]">学院名称</th>
            <th class="w-[86px]">专业代码</th>
            <th class="min-w-[160px]">专业名称</th>
            <th class="w-[100px]">专业建设成果</th>
            <th class="w-[104px]">类别</th>
            <th class="w-[56px]">学科</th>
            <th class="w-[62px]">获批时间</th>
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
            <td colspan="2">合计</td>
            <td class="num">{{ summary.total }}</td>
            <td colspan="2" class="num">{{ summary.honors }}</td>
            <td colspan="3">{{ summary.disciplines }} 个学科门类</td>
          </tr>
        </tfoot>
      </table>
    </div>

    <div class="legend">
      <p class="mb-2 text-[11.5px] text-[var(--ink-muted)]">专业建设成果图例</p>
      <div class="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-x-4 gap-y-1.5">
        <span
          v-for="item in HONOR_LEGEND"
          :key="item.symbol"
          class="text-[12px] leading-5 text-[var(--ink-secondary)]"
        >
          <b class="mr-1.5 text-[13px] text-[var(--accent)]">{{ item.symbol }}</b>{{ item.label }}
        </span>
      </div>
    </div>
  </div>
</template>

<script setup>
import { computed } from 'vue';
import { MAJORS_2025, HONOR_LEGEND, MAJORS_SUMMARY } from '@/data/majors2025.js';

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
  border: 1px solid var(--border-hairline);
  border-radius: var(--shape-md);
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
  color: var(--ink-secondary);
  background: var(--md-surface-container-lowest);
  border-bottom: 1px solid var(--border-hairline);
}

.majors-table td {
  padding: 5px 6px;
  vertical-align: top;
  color: var(--ink-secondary);
  border-bottom: 1px solid var(--border-hairline);
}

.majors-table tbody tr:last-child td {
  border-bottom: 0;
}

.majors-table tbody tr:hover td {
  background: color-mix(in srgb, var(--md-primary) 5%, transparent);
}

.majors-table .college {
  color: var(--ink-primary);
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
  font-family: var(--font-mono, ui-monospace, monospace);
  white-space: nowrap;
  color: var(--ink-primary);
}

.majors-table .name {
  color: var(--ink-primary);
}

.majors-table .num {
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
}

.majors-table .honors span {
  margin-right: 1.5px;
  color: var(--accent);
  font-size: 12px;
  cursor: help;
}

.majors-table tfoot td {
  padding: 8px;
  font-weight: 600;
  color: var(--ink-primary);
  background: var(--md-surface-container-low);
}

.legend {
  padding: 10px 12px;
  border-radius: var(--shape-md);
  background: var(--md-surface-container-low);
}

@media (prefers-reduced-motion: reduce) {
  .majors-table tbody tr:hover td {
    background: transparent;
  }
}
</style>
