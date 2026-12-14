import { createApp } from 'vue'
import App from './App.vue'
import './assets/main.css'
import overlayScroll from './directives/overlayScroll.js'
import ripple from './directives/ripple.js'
import { applyAcademicBase } from './services/academic/base.js'

// 教务地址必须在首屏请求前落地，保证本次运行的所有教务请求都指向正确站点。
applyAcademicBase()

createApp(App).directive('overlay-scroll', overlayScroll).directive('ripple', ripple).mount('#app')
