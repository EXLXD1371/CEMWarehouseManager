import { createApp } from 'vue'
import { createPinia } from 'pinia'
import ElementPlus, { ElMessage } from 'element-plus'
import zhCn from 'element-plus/es/locale/lang/zh-cn'
import 'element-plus/dist/index.css'
import './assets/main.css'
import App from './App.vue'
import { router } from './router'
import { ApiError } from './api'

const app = createApp(App)
app.use(createPinia()).use(router).use(ElementPlus, { locale: zhCn })
app.config.errorHandler = (error) => {
  ElMessage.error(error instanceof Error ? error.message : '操作失败，请重试')
  if (error instanceof ApiError && error.status === 401) void router.push('/login')
}
app.mount('#app')
