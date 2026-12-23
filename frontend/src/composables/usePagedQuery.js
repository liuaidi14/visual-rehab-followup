import { computed, reactive, ref } from 'vue'

/**
 * 分页查询的通用状态机。
 *
 * 每个列表页都要处理「筛选条件 + 页码 + 加载态 + 竞态」这四件事，
 * 抽出来后页面只关心列怎么渲染和行上有什么操作。
 */
export function usePagedQuery(fetcher, initialFilters = {}, options = {}) {
  const filters = reactive({ ...initialFilters })
  const pageNum = ref(1)
  const pageSize = ref(options.pageSize || 10)
  const list = ref([])
  const total = ref(0)
  const pages = ref(0)
  const loading = ref(false)
  const error = ref('')
  const loaded = ref(false)

  // 快速切换筛选时，旧请求可能后返回，用序号丢弃过期响应
  let seq = 0

  async function load(extra = {}) {
    const mine = ++seq
    loading.value = true
    error.value = ''
    try {
      const data = await fetcher({ pageNum: pageNum.value, pageSize: pageSize.value, ...filters, ...extra })
      if (mine !== seq) return
      list.value = data?.list || []
      total.value = Number(data?.total || 0)
      pages.value = Number(data?.pages || 0)
      loaded.value = true
    } catch (e) {
      if (mine !== seq) return
      error.value = e.message || '加载失败'
      list.value = []
      total.value = 0
      pages.value = 0
    } finally {
      if (mine === seq) loading.value = false
    }
  }

  function search() {
    pageNum.value = 1
    return load()
  }

  function goTo(n) {
    const target = Math.min(Math.max(1, Number(n) || 1), Math.max(1, pages.value))
    if (target === pageNum.value) return Promise.resolve()
    pageNum.value = target
    return load()
  }

  function changeSize(size) {
    pageSize.value = size
    pageNum.value = 1
    return load()
  }

  function reset() {
    Object.assign(filters, initialFilters)
    return search()
  }

  const isEmpty = computed(() => loaded.value && !loading.value && list.value.length === 0)

  return {
    filters,
    pageNum,
    pageSize,
    list,
    total,
    pages,
    loading,
    error,
    loaded,
    isEmpty,
    load,
    search,
    goTo,
    changeSize,
    reset,
  }
}
