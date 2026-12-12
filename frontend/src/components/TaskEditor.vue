<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { send } from '../api'
import { kinds, newGroup, validateTask, type Details, type Task, type Kind } from '../task'
import TaskAssets from './TaskAssets.vue'

const props = defineProps<{ task?: Task }>()
const emit = defineEmits<{ saved: [task: Task]; cancel: [] }>()
const draft = reactive<Details>(
  props.task
    ? JSON.parse(JSON.stringify(props.task.details))
    : {
        activity: {
          title: '',
          level: '',
          startsAt: '',
          location: '',
          leader: { name: '', phone: '' },
          participants: [],
          groups: [],
        },
        assets: [],
      },
)
const activity = draft.activity
const selected = ref<Kind[]>(activity.groups.map((g) => g.kind))
const groups = kinds.map(
  (kind) => activity.groups.find((g) => g.kind === kind) ?? reactive(newGroup(kind)),
)
const active = computed(() => groups.filter((g) => selected.value.includes(g.kind)))
const assigned = computed(
  () => new Set(active.value.flatMap((g) => g.positions.flatMap((p) => p.equipmentIds))),
)
watch(
  () => draft.assets.map((asset) => asset.id),
  (ids) => {
    for (const group of groups) {
      for (const position of group.positions) {
        position.equipmentIds = position.equipmentIds.filter((id) => ids.includes(id))
      }
    }
  },
)
const saving = ref(false)

async function save() {
  if (saving.value) return
  const data = { activity: { ...activity, groups: active.value }, assets: draft.assets }
  const error = validateTask(data)
  if (error) return ElMessage.warning(error)
  saving.value = true
  try {
    const result = await send<Task>(
      props.task ? '/tasks/' + props.task.id : '/tasks',
      {
        revision: props.task?.revision,
        activity: data.activity,
        assets: draft.assets.map(({ id, remark }) => ({ id, remark })),
      },
      props.task ? 'PUT' : 'POST',
    )
    emit('saved', result)
    ElMessage.success('任务已保存')
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <el-form label-position="top" @submit.prevent="save">
    <section class="panel">
      <h2>活动信息</h2>
      <div class="form-grid">
        <el-form-item label="活动名称" required
          ><el-input v-model="activity.title" maxlength="200" placeholder="填写活动名称"
        /></el-form-item>
        <el-form-item label="活动类型（可多选）" required>
          <el-checkbox-group v-model="selected"
            ><el-checkbox v-for="kind in kinds" :key="kind" :value="kind">{{
              kind
            }}</el-checkbox></el-checkbox-group
          >
        </el-form-item>
        <el-form-item label="活动等级" required>
          <el-radio-group v-model="activity.level"
            ><el-radio
              v-for="level in ['院级', '校级', '市级', '省级']"
              :key="level"
              :value="level"
              >{{ level }}</el-radio
            ></el-radio-group
          >
        </el-form-item>
        <el-form-item label="活动时间" required>
          <input
            v-model="activity.startsAt"
            class="date"
            type="datetime-local"
            aria-label="活动时间"
          />
        </el-form-item>
        <el-form-item label="活动地点" required
          ><el-input v-model="activity.location" maxlength="200" placeholder="填写活动地点"
        /></el-form-item>
      </div>
      <div class="form-grid">
        <el-form-item label="负责人" required
          ><el-input v-model="activity.leader.name" maxlength="80" placeholder="负责人姓名"
        /></el-form-item>
        <el-form-item label="负责人联系方式" required
          ><el-input v-model="activity.leader.phone" maxlength="64" placeholder="负责人联系方式"
        /></el-form-item>
      </div>
      <div class="section-heading">
        <h2>参与人员</h2>
        <el-button
          :disabled="activity.participants.length >= 200"
          @click="activity.participants.push({ name: '', phone: '' })"
          >＋ 添加人员</el-button
        >
      </div>
      <div v-for="(person, i) in activity.participants" :key="i" class="person">
        <el-input v-model="person.name" placeholder="参与人员姓名" maxlength="80" />
        <el-input v-model="person.phone" placeholder="参与人员联系方式" maxlength="64" />
        <el-button link type="danger" @click="activity.participants.splice(i, 1)">移除</el-button>
      </div>
    </section>
    <TaskAssets v-model="draft.assets" :assigned="assigned" />
    <section v-for="group in active" :key="group.kind" class="panel">
      <div class="section-heading">
        <h2>{{ group.kind }}机位安排</h2>
        <el-button
          :disabled="group.positions.length >= 100"
          @click="
            group.positions.push({ name: '', duty: '', equipmentIds: [], storage: '', owner: '' })
          "
          >＋ 添加{{ group.kind }}机位</el-button
        >
      </div>
      <div v-if="group.live" class="live">
        <el-form-item label="游机数量" required
          ><el-input-number v-model="group.live.roaming" :min="0" :max="999" :precision="0"
        /></el-form-item>
        <el-form-item label="固定机位数量" required
          ><el-input-number v-model="group.live.fixed" :min="0" :max="999" :precision="0"
        /></el-form-item>
        <el-form-item label="特种摄影"
          ><el-input v-model="group.live.special" placeholder="填写具体项目" maxlength="300"
        /></el-form-item>
      </div>
      <el-form-item v-else :label="group.kind + '时效'" required>
        <el-input
          v-model="group.deadline"
          :placeholder="group.kind + '交付时间或时限'"
          maxlength="120"
        />
      </el-form-item>
      <div v-for="(position, i) in group.positions" :key="i" class="position">
        <div class="section-heading">
          <strong>{{ group.kind }}机位 {{ i + 1 }}</strong>
          <el-button link type="danger" @click="group.positions.splice(i, 1)">删除机位</el-button>
        </div>
        <div class="form-grid">
          <el-form-item label="机位名称" required
            ><el-input v-model="position.name" maxlength="80" placeholder="机位名称"
          /></el-form-item>
          <el-form-item label="机位任务"
            ><el-input v-model="position.duty" maxlength="500" placeholder="机位任务"
          /></el-form-item>
          <el-form-item label="机位存储"
            ><el-input v-model="position.storage" maxlength="120" placeholder="存储介质或位置"
          /></el-form-item>
          <el-form-item label="机位负责人"
            ><el-input v-model="position.owner" maxlength="80" placeholder="机位负责人"
          /></el-form-item>
        </div>
        <el-form-item label="机位设备">
          <el-select
            v-model="position.equipmentIds"
            multiple
            filterable
            :multiple-limit="100"
            placeholder="从清单选择，可多选"
            no-data-text="请先在设备清单中选择设备"
          >
            <el-option
              v-for="asset in draft.assets"
              :key="asset.id"
              :value="asset.id"
              :label="asset.name + ' · ' + asset.id"
            />
          </el-select>
        </el-form-item>
      </div>
    </section>
    <div class="actions">
      <el-button :disabled="saving" @click="emit('cancel')">取消</el-button>
      <el-button type="primary" :loading="saving" native-type="submit">保存任务</el-button>
    </div>
  </el-form>
</template>

<style scoped>
h2 {
  margin-bottom: 18px;
}
.section-heading h2 {
  margin: 0;
}
.date {
  min-width: 0;
  width: 100%;
  padding: 4px 10px;
  border-radius: 7px;
  border: 1px solid #dcdfe6;
  color: #474e53;
  background: white;
  line-height: 22px;
}
.el-radio {
  margin-right: 14px;
}
.person,
.live {
  display: flex;
  gap: 12px;
  margin-bottom: 12px;
  align-items: center;
}
.live {
  flex-wrap: wrap;
}
.position {
  padding: 18px 0 0;
  border-top: 1px solid #e4ebe7;
  font-size: 14px;
}
.actions {
  justify-content: flex-end;
}
@media (max-width: 760px) {
  .person {
    display: grid;
    grid-template-columns: 1fr auto;
  }
  .person .el-button {
    grid-area: 1/2/3;
  }
  .live .el-input-number {
    width: 126px;
  }
}
</style>
