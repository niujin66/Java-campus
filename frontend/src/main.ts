import { createApp } from 'vue'
import { createPinia } from 'pinia'
import App from './App.vue'
import './styles/tokens.css'
import './style.css'
import './styles/refinement.css'

const app = createApp(App)
app.use(createPinia())
app.mount('#app')
