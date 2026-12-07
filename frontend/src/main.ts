import { createApp } from 'vue'
import { createPinia } from 'pinia'
import App from './App.vue'
import { registerHttpHandlers } from './api/http'
import { createCampusRouter } from './router'
import { useAuthStore } from './stores/auth'
import './styles/tokens.css'
import './style.css'
import './styles/refinement.css'
import './styles/auth.css'

const app = createApp(App)
const pinia = createPinia()
const router = createCampusRouter(pinia)
const auth = useAuthStore(pinia)
registerHttpHandlers({
  onAuthExpired: () => {
    if (!auth.user) return
    auth.clearSession()
    const current = router.currentRoute.value
    if (current.meta.requiresAuth) {
      void router.replace({ name: 'login', query: { redirect: current.fullPath } })
    }
  },
})
app.use(pinia)
app.use(router)
void router.isReady().then(() => app.mount('#app'))
