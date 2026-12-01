<script>
import { Comment, Fragment, Text, defineComponent, h, onBeforeUnmount, onMounted, ref } from 'vue';

/**
 * 响应式 M3E Bento 瀑布流网格（对标 Android LazyVerticalStaggeredGrid）
 *
 * 采用「外层 CSS Grid + 内部显式纵向列栈」实现真正无垂直空隙的瀑布流：
 * - 按容器实际宽度切换列数（默认 <560px 为 1 列、560–1059px 为 2 列、>=1060px 为 3 列），
 *   与 .academic-main 的容器查询断点完全同步；
 * - 保持从左到右的阅读优先级，并通过 data-weight 属性做最短列均衡；
 * - <details> 展开或卡片高度变化时稳定留在原列，不会出现 CSS multi-column 的跨列跳动。
 */
function flattenVNodes(vnodes, out = []) {
  for (const node of vnodes || []) {
    if (!node) continue;
    if (node.type === Comment) continue;
    if (node.type === Text && !String(node.children || '').trim()) continue;
    if (node.type === Fragment) {
      flattenVNodes(Array.isArray(node.children) ? node.children : [], out);
      continue;
    }
    out.push(node);
  }
  return out;
}

export default defineComponent({
  name: 'UiWaterfall',
  props: {
    maxCols: {
      type: Number,
      default: 3
    },
    twoColMin: {
      type: Number,
      default: 560
    },
    threeColMin: {
      type: Number,
      default: 1060
    },
    gridClass: {
      type: String,
      default: ''
    },
    gapClass: {
      type: String,
      default: 'gap-4 sm:gap-5'
    }
  },
  setup(props, { slots }) {
    const containerRef = ref(null);
    const colCount = ref(props.maxCols >= 2 ? 2 : 1);
    let ro = null;

    function computeCols(width) {
      if (width < props.twoColMin) return 1;
      if (props.maxCols >= 3 && width >= props.threeColMin) return 3;
      return Math.min(2, props.maxCols);
    }

    function updateCols() {
      const el = containerRef.value;
      if (!el) return;
      const w = el.clientWidth;
      if (w > 0) {
        colCount.value = computeCols(w);
      }
    }

    onMounted(() => {
      updateCols();
      if (typeof ResizeObserver === 'function' && containerRef.value) {
        ro = new ResizeObserver(() => updateCols());
        ro.observe(containerRef.value);
      } else if (typeof window !== 'undefined') {
        window.addEventListener('resize', updateCols);
      }
    });

    onBeforeUnmount(() => {
      ro?.disconnect();
      if (typeof window !== 'undefined') {
        window.removeEventListener('resize', updateCols);
      }
    });

    return () => {
      const children = flattenVNodes(slots.default ? slots.default() : []);
      const cols = Math.max(1, Math.min(props.maxCols, colCount.value));

      if (cols === 1) {
        return h(
          'div',
          {
            ref: containerRef,
            class: ['grid items-start', props.gapClass, props.gridClass],
            style: props.gridClass ? undefined : { gridTemplateColumns: 'minmax(0, 1fr)' }
          },
          [h('div', { class: ['flex flex-col min-w-0', props.gapClass] }, children)]
        );
      }

      const buckets = Array.from({ length: cols }, () => []);
      const heights = Array.from({ length: cols }, () => 0);

      for (const vnode of children) {
        let minIdx = 0;
        for (let i = 1; i < cols; i++) {
          if (heights[i] < heights[minIdx]) minIdx = i;
        }
        buckets[minIdx].push(vnode);
        const weight = Number(vnode.props?.['data-weight'] ?? 1);
        heights[minIdx] += Number.isFinite(weight) && weight > 0 ? weight : 1;
      }

      return h(
        'div',
        {
          ref: containerRef,
          class: ['grid items-start', props.gapClass, props.gridClass],
          style: props.gridClass ? undefined : { gridTemplateColumns: `repeat(${cols}, minmax(0, 1fr))` }
        },
        buckets.map((colNodes, idx) =>
          h('div', { key: idx, class: ['flex flex-col min-w-0', props.gapClass] }, colNodes)
        )
      );
    };
  }
});
</script>
