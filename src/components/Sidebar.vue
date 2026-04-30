<script setup lang="ts">
import { ref, computed, onMounted, onUnmounted, watch } from 'vue'
import { PlusIcon, ChatBubbleLeftIcon, ArrowRightOnRectangleIcon, EllipsisHorizontalIcon, ClockIcon, TrashIcon, MagnifyingGlassIcon, ArrowPathIcon, ArrowDownTrayIcon } from '@heroicons/vue/24/outline'
import ChatService from '../services/chat.service'

const props = defineProps<{
    currentUser?: any,
    history: any[],
    isLoading: boolean,
    currentSessionId?: number | null
}>()

const emit = defineEmits(['logout', 'auth-required', 'auth-failure', 'load-session', 'session-deleted', 'close-mobile', 'new-chat', 'refresh-history'])

const isDropdownOpen = ref(false)
const profileContainer = ref<HTMLElement | null>(null)
const searchQuery = ref('')
const pictureError = ref(false)
const deletedSessionIds = new Set<number>()
const processingDeleteId = ref<number | null>(null)
const processingDownloadId = ref<number | null>(null)
// fetchHistory removed: logic lifted to parent App.vue

const filteredHistory = computed(() => {
    if (!searchQuery.value.trim()) return props.history
    const q = searchQuery.value.toLowerCase()
    return props.history.filter(item => 
        item.title?.toLowerCase().includes(q) || 
        item.mode?.toLowerCase().includes(q)
    )
})

const deleteSession = async (id: number) => {
    processingDeleteId.value = id
    
    try {
        const success = await ChatService.deleteChatSession(id)
        if (success) {
            // Only notify parent after server confirmation so loading is visible
            emit('session-deleted', id)
        } else {
            console.error('Failed to delete chat session on server.')
            emit('refresh-history') // Sync back if something went wrong
        }
    } catch (error) {
        console.error('Failed to delete chat session:', error)
        emit('refresh-history')
    } finally {
        processingDeleteId.value = null
    }
}

const downloadSession = async (id: number) => {
    processingDownloadId.value = id
    try {
        const blob = await ChatService.downloadChatPdf(id)
        if (blob) {
            const url = window.URL.createObjectURL(blob)
            const a = document.createElement('a')
            a.href = url
            a.download = `Legal_Assistant_Chat_${id}.pdf`
            document.body.appendChild(a)
            a.click()
            window.URL.revokeObjectURL(url)
            document.body.removeChild(a)
        }
    } catch (error) {
        console.error('Failed to download PDF:', error)
        alert('Failed to generate PDF. Please try again.')
    } finally {
        processingDownloadId.value = null
    }
}

onMounted(() => {
    window.addEventListener('click', handleClickOutside)
})

// watch removed: logic lifted to parent App.vue

const userInitials = computed(() => {
    if (!props.currentUser) return 'GU'
    const name = props.currentUser.username || ''
    const parts = name.split(/[._\s]/)
    if (parts.length >= 2) {
        return (parts[0][0] + (parts[1]?.[0] || '')).toUpperCase()
    }
    return name.slice(0, 2).toUpperCase() || '??'
})

const toggleDropdown = () => {
    isDropdownOpen.value = !isDropdownOpen.value
}

const handleClickOutside = (event: MouseEvent) => {
    if (profileContainer.value && !profileContainer.value.contains(event.target as Node)) {
        isDropdownOpen.value = false
    }
}

onUnmounted(() => {
    window.removeEventListener('click', handleClickOutside)
})

const handleAction = () => {
    isDropdownOpen.value = false
    if (props.currentUser) {
        emit('logout')
    } else {
        emit('auth-required')
    }
}

const handleLoadSession = (sessionId: number) => {
    emit('load-session', sessionId)
    emit('close-mobile')
}

// defineExpose fetchHistory removed
</script>

<template>
  <aside class="sidebar-container">
    <!-- Header -->
    <div class="sidebar-header">
        <button 
            @click="emit('new-chat')"
            class="btn-new-chat"
        >
            <PlusIcon class="size-5" />
            <span class="font-medium">New Chat</span>
        </button>
    </div>

    <!-- History List -->
    <div class="sidebar-history">
        <h3 class="sidebar-section-title flex items-center justify-between group/title">
            <div class="flex items-center gap-2">
                <ClockIcon class="size-3" />
                History
            </div>
            <button 
                v-if="currentUser" 
                @click="() => emit('refresh-history')" 
                class="opacity-0 group-hover/title:opacity-100 transition-opacity p-1 hover:bg-slate-800 rounded"
                title="Refresh history"
                :disabled="isLoading"
            >
                <ArrowPathIcon class="size-3 text-slate-500" :class="{ 'animate-spin': isLoading }" />
            </button>
        </h3>

        <!-- Search History -->
        <div v-if="props.history.length > 0" class="px-2 mb-3">
            <div class="relative group">
                <MagnifyingGlassIcon class="size-4 absolute left-2.5 top-1/2 -translate-y-1/2 text-slate-500 group-focus-within:text-slate-300 transition-colors" />
                <input 
                    v-model="searchQuery"
                    type="text" 
                    placeholder="Search history..." 
                    class="w-full bg-slate-800 border border-slate-700 rounded-lg pl-9 pr-3 py-1.5 text-xs text-slate-200 placeholder:text-slate-500 focus:outline-none focus:ring-1 focus:ring-slate-600 focus:border-slate-600 transition-all"
                />
            </div>
        </div>
        
        <div v-if="filteredHistory.length === 0 && props.history.length > 0" class="px-3 py-4 text-center">
            <p class="text-xs text-slate-500">No matches found</p>
        </div>

        <TransitionGroup name="list" tag="div">
            <div 
                v-for="item in filteredHistory" 
                :key="item.id"
                class="group flex items-center gap-1 px-1 rounded-lg hover:bg-slate-800/50 transition-colors"
                :class="{ 'bg-slate-800/80': currentSessionId === item.id }"
            >
                <button 
                    @click="handleLoadSession(item.id)"
                    class="flex-1 flex items-center gap-3 py-2.5 pl-2 min-w-0 text-left"
                >
                    <ChatBubbleLeftIcon class="size-4 shrink-0 text-slate-500 group-hover:text-slate-300" />
                    <span class="text-sm text-slate-300 group-hover:text-white truncate">{{ item.title }}</span>
                </button>
                
                <div 
                    class="flex items-center gap-0.5 shrink-0" 
                    :class="processingDeleteId === item.id || processingDownloadId === item.id ? 'opacity-100' : 'opacity-0 group-hover:opacity-100 transition-all'"
                >
                    <button 
                        @click.stop="downloadSession(item.id)"
                        class="p-1.5 text-slate-500 hover:text-indigo-400 rounded-md hover:bg-slate-700/50"
                        title="Download PDF"
                        :disabled="processingDownloadId === item.id || processingDeleteId === item.id"
                    >
                        <ArrowPathIcon v-if="processingDownloadId === item.id" class="size-3.5 animate-spin text-indigo-400" />
                        <ArrowDownTrayIcon v-else class="size-3.5" />
                    </button>
                    <button 
                        @click.stop="deleteSession(item.id)"
                        class="p-1.5 text-slate-500 hover:text-red-400 rounded-md hover:bg-slate-700/50"
                        title="Delete chat"
                        :disabled="processingDeleteId === item.id || processingDownloadId === item.id"
                    >
                        <ArrowPathIcon v-if="processingDeleteId === item.id" class="size-3.5 animate-spin text-red-400" />
                        <TrashIcon v-else class="size-3.5" />
                    </button>
                </div>
            </div>
        </TransitionGroup>
    </div>

    <!-- User Profile with Dropdown -->
    <div class="sidebar-profile" ref="profileContainer">
        <div class="profile-dropdown-container">
            <!-- Dropdown Menu -->
            <transition name="fade">
                <div v-if="isDropdownOpen" class="profile-dropdown-menu">
                    <button @click="handleAction" class="dropdown-item">
                        <ArrowRightOnRectangleIcon class="size-4" />
                        <span>{{ currentUser ? 'Logout' : 'Login / Sign Up' }}</span>
                    </button>
                </div>
            </transition>

            <!-- Profile Card (Trigger) -->
            <div 
                @click.stop="toggleDropdown" 
                class="profile-card"
                :class="{ 'profile-card-active': isDropdownOpen }"
            >
                <div class="profile-avatar" :class="{ 'profile-avatar-guest': !currentUser }">
                    <img 
                        v-if="currentUser?.picture && !pictureError" 
                        :src="currentUser.picture" 
                        :alt="currentUser.username"
                        referrerpolicy="no-referrer"
                        class="size-full rounded-lg object-cover"
                        @error="pictureError = true"
                    />
                    <span v-else>{{ userInitials }}</span>
                </div>
                <div class="profile-info">
                    <p class="profile-name">{{ currentUser?.username || 'Guest User' }}</p>
                </div>
                <EllipsisHorizontalIcon class="size-5 text-slate-500 ml-auto" />
            </div>
        </div>
    </div>
  </aside>
</template>

<style scoped>
/* List Transitions */
.list-enter-active,
.list-leave-active {
  transition: all 0.4s ease;
}

.list-enter-from,
.list-leave-to {
  opacity: 0;
  transform: translateX(-20px);
}

/* Ensure smooth moving of other items */
.list-move {
  transition: transform 0.4s ease;
}

/* Ensure items are correctly positioned during leaving */
.list-leave-active {
  position: absolute;
  width: calc(100% - 16px); /* accounting for padding */
}
</style>
