<script setup lang="ts">
import { computed, ref } from 'vue'
import { api } from '../api'
import type { Equipment, Page } from '../types'
import type { Asset } from '../task'

const assets = defineModel<Asset[]>({ required: true })
const props = defineProps<{ assigned: Set<string> }>()
const open = ref(false)
const loading = ref(false)
const available = ref<Equipment[]>([])
const query = ref('')
const selected = computed(() => new Set(assets.value.map((a) => a.id)))
const filtered = computed(() =>
  available.value.filter((e) =>
    [e.id, e.name, e.remark].join(' ').toLowerCase().includes(query.value.trim().toLowerCase()),
  ),
)
const candidates = computed(() => filtered.value.filter((e) => !props.assigned.has(e.id)))
const marked = computed(() => candidates.value.filter((e) => selected.value.has(e.id)).length)

async function pick() {
  query.value = ''
  open.value = true
  loading.value = true
  available.value = []
  try {
    const rows: Equipment[] = []
    for (let page = 1; ; page++) {
      const result = await api<Page<Equipment>>('/equipment?state=AVAILABLE&size=500&page=' + page)
      rows.push(...result.items)
      if (!result.items.length || rows.length >= result.total) break
    }
    available.value = rows
  } finally {
    loading.value = false
  }
}
function toggle(rows: Equipment[], checked: boolean) {
  const codes = new Set(rows.map((e) => e.id))
  if (!checked) {
    assets.value = assets.value.filter((a) => !codes.has(a.id) || props.assigned.has(a.id))
    return
  }
  for (const { id, name, remark } of rows) {
    if (!selected.value.has(id) && assets.value.length < 500)
      assets.value.push({ id, name, remark })
  }
}
</script>

<template>
  <section class="panel">
    <div class="section-heading">
      <div>
        <h2>设备清单 · {{ assets.length }} 件</h2>
        <p>每件数量为 1。保存任务不占用库存，实际出库请办理借出。</p>
      </div>
      <el-button type="primary" plain @click="pick">选择设备</el-button>
    </div>
    <div v-for="(asset, i) in assets" :key="asset.id" class="asset-line">
      <span
        ><span class="code">{{ asset.id }}</span
        >&emsp;{{ asset.name }}</span
      >
      <el-input
        v-model="asset.remark"
        maxlength="2000"
        type="textarea"
        autosize
        placeholder="设备备注"
      />
      <el-button v-if="!assigned.has(asset.id)" link type="danger" @click="assets.splice(i, 1)"
        >移除</el-button
      >
      <small v-else title="请先从机位中移除这件设备">已分配</small>
    </div>
    <el-dialog
      v-model="open"
      title="选择在库可用设备"
      class="responsive-dialog"
      width="650px"
      top="6vh"
      append-to-body
    >
      <el-input v-model="query" placeholder="按设备编号、名称或备注搜索" clearable />
      <el-checkbox
        :model-value="marked > 0 && marked === candidates.length"
        :indeterminate="marked > 0 && marked < candidates.length"
        :disabled="!candidates.length || candidates.length - marked + assets.length > 500"
        @change="toggle(candidates, Boolean($event))"
      >
        全选筛选结果（{{ filtered.length }}）
      </el-checkbox>
      <div v-loading="loading" class="options">
        <label v-for="e in filtered" :key="e.id">
          <input
            type="checkbox"
            :checked="selected.has(e.id)"
            :disabled="assigned.has(e.id) || (!selected.has(e.id) && assets.length >= 500)"
            @change="toggle([e], !selected.has(e.id))"
          />
          <span
            ><span class="code">{{ e.id }}</span
            >&emsp;{{ e.name }}<small v-if="e.remark">{{ e.remark }}</small></span
          >
        </label>
        <p v-if="!loading && !filtered.length">暂无符合条件的设备</p>
      </div>
      <template #footer>
        <div class="summary">
          <span>已选 {{ assets.length }} / 500 件 · 已分配设备需先解除机位关联</span
          ><el-button type="primary" @click="open = false">完成选择</el-button>
        </div>
      </template>
    </el-dialog>
  </section>
</template>

<style scoped>
.asset-line {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(0, 1fr) 60px;
  align-items: center;
  gap: 10px;
  padding: 10px 0;
  border-top: 1px solid #edf1eb;
  font-size: 14px;
  overflow-wrap: anywhere;
}
.options {
  max-height: 50dvh;
  min-height: 64px;
  overflow: auto;
}
.options label {
  display: flex;
  gap: 12px;
  align-items: center;
  cursor: pointer;
  padding: 12px 4px;
  border-top: 1px solid #edf1eb;
  overflow-wrap: anywhere;
}
.options label:has(:checked) {
  background: #edf5f1;
}
input {
  accent-color: #176957;
  width: 18px;
  height: 18px;
  flex-shrink: 0;
}
small {
  display: block;
  color: #63766b;
  margin-top: 4px;
}
.summary {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
  font-size: 12px;
  text-align: left;
}
@media (max-width: 960px) {
  .asset-line {
    grid-template-columns: 1fr auto;
  }
  .asset-line .el-textarea {
    grid-area: 2/1/3/3;
  }
  .options {
    max-height: max(75px, calc(85dvh - 190px));
  }
}
</style>
