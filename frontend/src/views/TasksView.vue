<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { api, send } from '../api'
import { useSession } from '../stores/session'
import type { Summary } from '../task'
import { timeText, type Page } from '../types'

const session = useSession()
const result = ref<Page<Summary>>({ items: [], total: 0, page: 1, size: 20 })
const query = ref('')
const loading = ref(false)
const pending = ref(new Set<number>())

async function load(page = 1) {
  loading.value = true
  try {
    result.value = await api('/tasks?page=' + page + '&query=' + encodeURIComponent(query.value))
  } finally {
    loading.value = false
  }
}
async function toggle(row: Summary) {
  pending.value.add(row.id)
  try {
    const change = await send<Pick<Summary, 'completed' | 'revision'>>(
      '/tasks/' + row.id + '/completion',
      { revision: row.revision, completed: !row.completed },
      'PUT',
    )
    Object.assign(row, change)
  } finally {
    pending.value.delete(row.id)
  }
}
onMounted(() => load())
</script>

<template>
  <div>
    <div class="page-heading">
      <div>
        <p class="eyebrow">TASKS</p>
        <h1>任务领用</h1>
      </div>
      <el-button v-if="session.user?.canOperate" type="primary" @click="$router.push('/tasks/new')"
        >＋ 新建任务</el-button
      >
    </div>
    <section v-loading="loading" class="panel">
      <div class="filters">
        <el-input
          v-model="query"
          clearable
          placeholder="搜索任务名称、地点或负责人"
          @clear="load()"
          @keyup.enter="load()"
        />
        <el-button @click="load()">查询</el-button>
      </div>
      <div class="task-row labels">
        <span>任务日期</span><span>任务名称</span><span>负责人</span><span>完成状态</span>
      </div>
      <div v-for="row in result.items" :key="row.id" class="task-row entry">
        <time>{{ timeText(row.startsAt).slice(0, 16) }}</time>
        <RouterLink :to="'/tasks/' + row.id">{{ row.title }}</RouterLink>
        <span class="leader">{{ row.leader }}</span>
        <div class="status">
          <el-switch
            v-if="session.user?.canOperate"
            :model-value="row.completed"
            :loading="pending.has(row.id)"
            :aria-label="row.title + '完成状态'"
            @change="toggle(row)"
          />
          <span :class="{ done: row.completed }">{{ row.completed ? '已完成' : '未完成' }}</span>
        </div>
      </div>
      <el-empty
        v-if="!loading && !result.total"
        :description="query ? '没有匹配的任务' : '暂无任务领用记录'"
      />
      <div class="pagination">
        <span>共 {{ result.total }} 条任务</span>
        <el-pagination
          :current-page="result.page"
          :total="result.total"
          :page-size="result.size"
          layout="prev, pager, next"
          @current-change="load"
        />
      </div>
    </section>
  </div>
</template>

<style scoped>
.task-row {
  display: grid;
  grid-template-columns: 20% 1fr 18% 108px;
  align-items: center;
  gap: 14px;
  padding: 15px;
  font-size: 14px;
  overflow-wrap: anywhere;
  border-bottom: 1px solid #edf1eb;
}
.labels {
  color: #61776c;
  background: #f7f9f7;
  font-size: 12px;
}
time {
  font-variant-numeric: tabular-nums;
  color: #586f65;
  font-size: 13px;
}
.entry a {
  font-weight: 600;
}
.entry a:hover {
  text-decoration: underline;
}
.status {
  display: flex;
  align-items: center;
  gap: 10px;
  color: #916122;
  font-size: 13px;
}
.done {
  color: #176957;
}
@media (max-width: 900px) {
  .filters .el-input {
    flex: 1;
    min-width: 0;
  }
  .page-heading {
    flex-flow: row wrap;
    align-items: center;
  }
  .labels {
    display: none;
  }
  .entry {
    grid-template-columns: 1fr auto;
    padding: 18px 0;
    gap: 8px;
  }
  .entry a {
    grid-area: 1/1/2/3;
    font-size: 16px;
  }
  .leader {
    grid-area: 3/1;
    font-size: 13px;
  }
  .leader::before {
    content: '负责人 · ';
    color: #677c72;
  }
  .status {
    grid-area: 2/2/4;
  }
}
</style>
