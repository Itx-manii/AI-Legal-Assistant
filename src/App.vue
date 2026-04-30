<script setup lang="ts">
import { ref, watch, nextTick, computed, onMounted, onUnmounted } from 'vue'
import { Bars3Icon, UserCircleIcon, ArrowRightOnRectangleIcon } from '@heroicons/vue/24/outline'

import Sidebar from './components/Sidebar.vue'
import ChatInterface from './components/ChatInterface.vue'
import AuthModal from './components/AuthModal.vue'
import LogoutModal from './components/LogoutModal.vue'
import AdminPanel from './components/AdminPanel.vue'
import AuthService from './services/auth.service'
import ChatService from './services/chat.service'

const showAuth = ref(false)
const authTab = ref<'login' | 'signup'>('login')
const currentUser = ref<any>(AuthService.getCurrentUser())
const isLoggedIn = ref(!!currentUser.value)
const sidebarOpen = ref(false)
const showLogoutModal = ref(false)
const topBarPictureError = ref(false)
const history = ref<any[]>([])
const isHistoryLoading = ref(false)
let fetchDebounceTimer: ReturnType<typeof setTimeout> | null = null

watch(currentUser, () => { topBarPictureError.value = false })

// Init mode based on login state, but we will allow overrides
const userMode = ref<'simple' | 'lawyer'>(isLoggedIn.value ? 'lawyer' : 'simple')
const showAdminPanel = ref(sessionStorage.getItem('showAdminPanel') === 'true')
const isAdmin = computed(() => currentUser.value?.role === 'ROLE_ADMIN')

watch(isLoggedIn, (val) => {
    // When login status changes (login or logout), default back to simple mode first
    userMode.value = 'simple'
    if (!val) {
        showAdminPanel.value = false
        history.value = []
    } else {
        fetchHistory()
    }
})

watch(showAdminPanel, (val) => {
    sessionStorage.setItem('showAdminPanel', val.toString())
})

const toggleSidebar = () => {
  sidebarOpen.value = !sidebarOpen.value
}

const toggleAdminPanel = () => {
    showAdminPanel.value = !showAdminPanel.value
    // Update browser history for back/forward buttons
    if (showAdminPanel.value) {
        window.history.pushState({ view: 'admin' }, '', '?view=admin')
    } else {
        window.history.pushState({ view: 'chat' }, '', '/')
    }
}

const fetchHistory = async (debounce = false) => {
    if (debounce) {
        if (fetchDebounceTimer) clearTimeout(fetchDebounceTimer)
        fetchDebounceTimer = setTimeout(() => fetchHistory(false), 600)
        return
    }

    if (isLoggedIn.value) {
        isHistoryLoading.value = true
        try {
            const raw = await ChatService.getChatHistory()
            history.value = raw
        } catch (error: any) {
            console.error('[App] Failed to fetch history:', error)
            handleAuthFailure(error)
        } finally {
            isHistoryLoading.value = false
        }
    } else {
        history.value = []
        isHistoryLoading.value = false
    }
}

const handlePopState = (event: PopStateEvent) => {
    if (event.state && event.state.view === 'admin') {
        showAdminPanel.value = true
    } else {
        showAdminPanel.value = false
    }
}

onMounted(() => {
    if (isLoggedIn.value) fetchHistory()
    window.addEventListener('popstate', handlePopState)
    
    // Check initial URL
    const urlParams = new URLSearchParams(window.location.search)
    if (urlParams.get('view') === 'admin' && isAdmin.value) {
        showAdminPanel.value = true
    }
})

onUnmounted(() => {
    window.removeEventListener('popstate', handlePopState)
})

const openAuth = (tab: 'login' | 'signup') => {
    authTab.value = tab
    showAuth.value = true
}

const handleLogin = async () => {
    const user = AuthService.getCurrentUser()
    currentUser.value = user
    isLoggedIn.value = true
    showAuth.value = false
    
    // Ensure fresh chat on login
    if (chatInterfaceRef.value) {
        await chatInterfaceRef.value.clearChat()
    }
}

const handleLogout = () => {
    showLogoutModal.value = true
}

const confirmLogout = () => {
    showLogoutModal.value = false
    
    // Clear chat UI immediately (this now handles background saving internally)
    if (chatInterfaceRef.value) {
        chatInterfaceRef.value.clearChat()
    }

    // Update global auth state
    AuthService.logout()
    isLoggedIn.value = false
    currentUser.value = null
}

const handleAuthRequired = () => {
    if (!isLoggedIn.value) {
        openAuth('login')
    }
}

const handleAuthFailure = (error?: any) => {
    // If error is provided, check if it's 401. If no error is provided, assume it's a direct auth failure trigger.
    if (!error || error?.message === 'Unauthorized' || error?.status === 401) {
        console.warn('Authentication session expired or invalid. Logging out.');
        AuthService.logout()
        isLoggedIn.value = false
        currentUser.value = null
        openAuth('login')
    }
}

const chatInterfaceRef = ref<InstanceType<typeof ChatInterface> | null>(null)
const sidebarRef = ref<InstanceType<typeof Sidebar> | null>(null)
const activeSessionId = ref<number | null>(null)

const handleNewChat = async () => {
    if (chatInterfaceRef.value) {
        await chatInterfaceRef.value.clearChat()
    }
    // Also close mobile sidebar if open
    sidebarOpen.value = false
}

const handleLoadSession = async (sessionId: number) => {
    try {
        const session = await ChatService.getChatSession(sessionId)
        if (session && chatInterfaceRef.value) {
            chatInterfaceRef.value.loadSession(session)
        }
    } catch (error) {
        handleAuthFailure(error)
    }
}

const handleSessionDeleted = (id: number) => {
    console.log(`Session delete event received for ID: ${id}. Current session: ${activeSessionId.value}`);
    
    // Optimistic Update: Remove from history array
    history.value = history.value.filter(item => Number(item.id) !== Number(id));

    if (chatInterfaceRef.value && Number(activeSessionId.value) === Number(id)) {
        console.log('Clearing active chat because it matches the deleted session.');
        chatInterfaceRef.value.clearChat(true)
    }
}
</script>

<template>
  <div class="app-container">
    
    <!-- Auth Modal -->
    <transition
      enter-active-class="auth-transition-enter-active"
      enter-from-class="auth-transition-enter-from"
      enter-to-class="auth-transition-enter-to"
      leave-active-class="auth-transition-leave-active"
      leave-from-class="auth-transition-leave-from"
      leave-to-class="auth-transition-leave-to"
    >
      <AuthModal 
        v-if="showAuth" 
        :initial-tab="authTab"
        @login="handleLogin" 
        @close="showAuth = false" 
      />
    </transition>

    <!-- Logout Modal -->
    <transition
      enter-active-class="auth-transition-enter-active"
      enter-from-class="auth-transition-enter-from"
      enter-to-class="auth-transition-enter-to"
      leave-active-class="auth-transition-leave-active"
      leave-from-class="auth-transition-leave-from"
      leave-to-class="auth-transition-leave-to"
    >
      <LogoutModal 
        v-if="showLogoutModal"
        :user="currentUser"
        @confirm="confirmLogout"
        @close="showLogoutModal = false"
      />
    </transition>



    <!-- Mobile Sidebar Backdrop -->
    <div 
      v-if="sidebarOpen" 
      @click="sidebarOpen = false"
      class="sidebar-backdrop"
    ></div>

    <!-- Sidebar -->
    <div 
      v-if="!showAdminPanel"
      class="sidebar-wrapper"
      :class="sidebarOpen ? 'sidebar-open' : 'sidebar-closed'"
    >
      <Sidebar 
        ref="sidebarRef"
        :current-user="currentUser"
        :history="history"
        :is-loading="isHistoryLoading"
        :current-session-id="activeSessionId"
        @logout="handleLogout"
        @auth-required="handleAuthRequired"
        @auth-failure="handleAuthFailure"
        @load-session="handleLoadSession"
        @session-deleted="handleSessionDeleted"
        @refresh-history="() => fetchHistory(false)"
        @close-mobile="sidebarOpen = false" 
        @new-chat="handleNewChat" 
      />
    </div>

    <!-- Main Content -->
    <div class="main-content">
      
      <!-- Top Bar -->
      <header 
        class="top-bar transition-all duration-300"
        :class="{ 'admin-header-active !bg-[#0e172a] !border-white/5 shadow-2xl': showAdminPanel }"
      >
        <div class="flex items-center gap-3">
          <button v-if="!showAdminPanel" @click="toggleSidebar" class="menu-toggle">
            <Bars3Icon class="size-6" />
          </button>
          <div 
            class="logo-container cursor-pointer select-none" 
            @click="() => { showAdminPanel = false; handleNewChat(); }"
          >
            <div 
              class="logo-icon transition-all duration-300 overflow-hidden"
              :class="{ 'brightness-0 invert': showAdminPanel }"
            >
              <img src="./assets/logo.png" alt="Logo" class="w-full h-full object-contain" />
            </div>
            <h1 
              class="app-title transition-all duration-300"
              :class="{ '!text-white !font-bold tracking-tight !ml-0': showAdminPanel }"
            >
              AI - Legal Assistant
            </h1>
          </div>
        </div>

        <!-- Auth Controls (Replaces Mode Toggle) -->
        <div v-if="!isLoggedIn" class="auth-controls">
            <button 
                @click="openAuth('login')"
                class="btn-login"
            >
                Login
            </button>
            <button 
                @click="openAuth('signup')"
                class="btn-signup"
            >
                Sign Up
            </button>
        </div>
        <div v-else class="flex items-center gap-3">
            <button 
                v-if="isAdmin" 
                @click="toggleAdminPanel"
                class="px-3 py-1.5 text-sm font-medium rounded-lg border transition-colors mx-2"
                :class="showAdminPanel ? 'bg-indigo-600/20 border-indigo-500/30 text-indigo-200 hover:bg-indigo-500/30' : 'bg-slate-800 border-slate-700 text-slate-300 hover:bg-slate-700 hover:text-slate-200'"
            >
                {{ showAdminPanel ? 'Back to Chat' : 'Admin Panel' }}
            </button>
            <div 
              class="user-badge overflow-hidden p-0 px-1 transition-all duration-300"
              :class="{ '!bg-indigo-950/40 !border-indigo-500/20 !text-indigo-200 ring-1 ring-white/5 shadow-inner': showAdminPanel }"
            >
                <img 
                    v-if="currentUser?.picture && !topBarPictureError" 
                    :src="currentUser.picture" 
                    :alt="currentUser.username"
                    referrerpolicy="no-referrer"
                    class="size-7 rounded-full object-cover mr-1 ring-1 ring-white/10"
                    @error="topBarPictureError = true"
                />
                <UserCircleIcon v-else class="size-5" :class="showAdminPanel ? 'text-indigo-400' : 'text-slate-600'" />
                <span 
                  class="user-name pr-2 transition-colors duration-300"
                  :class="{ '!text-indigo-200 font-medium': showAdminPanel }"
                >
                  {{ currentUser?.username || 'User' }}
                </span>
            </div>
            <button 
                @click="handleLogout"
                class="btn-logout transition-all duration-300"
                :class="{ 'hover:!bg-red-500/10 !text-slate-400 hover:!text-red-400': showAdminPanel }"
                title="Logout"
            >
                <ArrowRightOnRectangleIcon class="size-5" />
            </button>
        </div>
      </header>

      <!-- Main Content Area -->
      <main 
        class="chat-main-area" 
        :class="{ 'custom-scrollbar custom-scrollbar-dark': showAdminPanel }"
        style="overflow-y: auto;"
      >
        <AdminPanel v-if="showAdminPanel" />
        <ChatInterface 
            v-else
            ref="chatInterfaceRef"
            :user-mode="userMode" 
            :is-logged-in="isLoggedIn"
            @update:session-id="id => activeSessionId = id"
            @auth-required="handleAuthRequired"
            @auth-failure="handleAuthFailure"
            @session-saved="fetchHistory(true)"
        />
      </main>

    </div>

  </div>
</template>


