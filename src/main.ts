import './assets/main.css'
import '../css/style.css'
import { createApp } from 'vue'
import App from './App.vue'

import vue3GoogleLogin from 'vue3-google-login'

const app = createApp(App)

// Prevent multiple initializations of Google Login (common with HMR)
if (!(window as any).googleLoginInitialized) {
    app.use(vue3GoogleLogin, {
        clientId: '51227180247-qpg6jh6kkrr5jse3g1hds4ksuk7g7shi.apps.googleusercontent.com'
    })
    ;(window as any).googleLoginInitialized = true
} else {
    // Still use the plugin for components, but avoid duplicate script/init logic if possible
    // Note: app.use is safe to call twice on the instance, but we want to avoid the library's init side-effects
    app.use(vue3GoogleLogin, {
        clientId: '51227180247-qpg6jh6kkrr5jse3g1hds4ksuk7g7shi.apps.googleusercontent.com'
    })
}


app.mount('#app')

