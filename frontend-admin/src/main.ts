import { createApp } from 'vue'
import { createPinia } from 'pinia'
import ElementPlus from 'element-plus'
import 'element-plus/dist/index.css'
import './styles/tokens.css'
import './styles/overrides.css'
import App from './App.vue'
import router from './router'
import { initThemeMode } from './utils/theme'
import { focusableScroll } from './directives/focusableScroll'

initThemeMode()
createApp(App)
  .use(createPinia())
  .use(router)
  .use(ElementPlus)
  .directive('focusable-scroll', focusableScroll)
  .mount('#app')
