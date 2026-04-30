<script setup lang="ts">
import { ref, watch, nextTick, onMounted, computed } from 'vue'
import { marked } from 'marked'
import { PaperAirplaneIcon, PaperClipIcon } from '@heroicons/vue/24/solid'
import { StopIcon } from '@heroicons/vue/24/solid'
import { UserGroupIcon, ScaleIcon, SparklesIcon, UserIcon, DocumentArrowUpIcon, XMarkIcon, TrashIcon, BookOpenIcon, ArrowPathIcon } from '@heroicons/vue/24/outline'
import ChatService from '../services/chat.service';

const props = defineProps<{
    userMode: 'simple' | 'lawyer',
    isLoggedIn: boolean
}>()

interface Message {
    id: number
    role: 'user' | 'ai'
    text: string
    displayedText?: string
    isTyping?: boolean
    timestamp: Date
    ragUsed?: boolean
    mode?: 'simple' | 'lawyer'
    file?: {
        name: string
        type: string
    }
}

const messages = ref<Message[]>([])
const simpleMessages = ref<Message[]>([])
const lawyerMessages = ref<Message[]>([])
const currentSessionId = ref<number | null>(null)

const input = ref('')
const isTyping = ref(false)
const generatingMode = ref<'simple' | 'lawyer' | null>(null)
const activeGenerations = ref(new Set<number | null>())
const activeAiMessages = new Map<number | null, any>()
const currentAbortController = ref<AbortController | null>(null)
const isSaving = ref(false)
const pendingSave = ref(false)
const scrollContainer = ref<HTMLElement | null>(null)
const selectedMode = ref<'simple' | 'lawyer'>(props.userMode)
const charQueue = ref<string[]>([])
let typewriterInterval: any = null
const currentStatus = ref('')
const isUploading = ref(false)
const fileInput = ref<HTMLInputElement | null>(null)
const pendingFile = ref<File | null>(null)

const emit = defineEmits(['auth-required', 'auth-failure', 'session-saved', 'update:sessionId'])

const STORAGE_KEYS = {
    SIMPLE: 'legal_chat_simple_v2',
    LAWYER: 'legal_chat_lawyer_v2',
    SELECTED_MODE: 'legal_chat_selected_mode_v2',
    SESSION_ID: 'legal_chat_session_id_v2'
}

const saveToStorage = (mode: 'simple' | 'lawyer', msgList: Message[]) => {
    const key = mode === 'simple' ? STORAGE_KEYS.SIMPLE : STORAGE_KEYS.LAWYER
    localStorage.setItem(key, JSON.stringify(msgList))
}

const loadFromStorage = (mode: 'simple' | 'lawyer'): Message[] => {
    const key = mode === 'simple' ? STORAGE_KEYS.SIMPLE : STORAGE_KEYS.LAWYER
    const stored = localStorage.getItem(key)
    if (stored) {
        try {
            const parsed = JSON.parse(stored)
            return parsed.map((m: any) => ({
                ...m,
                timestamp: new Date(m.timestamp)
            }))
        } catch (e) {
            console.error('Failed to parse chat history', e)
        }
    }
    return []
}

onMounted(async () => {
    simpleMessages.value = loadFromStorage('simple')
    lawyerMessages.value = loadFromStorage('lawyer')
    
    let savedMode = localStorage.getItem(STORAGE_KEYS.SELECTED_MODE) as 'simple' | 'lawyer' | null
    if (!savedMode) {
        savedMode = selectedMode.value
        localStorage.setItem(STORAGE_KEYS.SELECTED_MODE, savedMode)
    }
    
    selectedMode.value = savedMode
    const rawMsgs = savedMode === 'simple' ? [...simpleMessages.value] : [...lawyerMessages.value]
    // CRITICAL: Ensure no message is stuck in 'typing' state after refresh
    messages.value = rawMsgs.map(m => ({ ...m, isTyping: false }))

    const savedId = localStorage.getItem(STORAGE_KEYS.SESSION_ID)
    if (savedId) {
        currentSessionId.value = parseInt(savedId)
    }

    if (messages.value.length > 0) {
        scrollToBottom()
    }
})

// ── Persistence ────────────────────────────────────────────────────────────
watch(messages, (newMsgs) => {
    if (selectedMode.value === 'simple') {
        simpleMessages.value = [...newMsgs]
        saveToStorage('simple', simpleMessages.value)
    } else {
        lawyerMessages.value = [...newMsgs]
        saveToStorage('lawyer', lawyerMessages.value)
    }
}, { deep: true })

watch(selectedMode, (newMode) => {
    localStorage.setItem(STORAGE_KEYS.SELECTED_MODE, newMode)
})

watch(currentSessionId, (newId) => {
    emit('update:sessionId', newId)
    if (newId) {
        localStorage.setItem(STORAGE_KEYS.SESSION_ID, newId.toString())
    } else {
        localStorage.removeItem(STORAGE_KEYS.SESSION_ID)
    }
}, { immediate: true })

const handleModeChange = (mode: 'simple' | 'lawyer') => {
    if (selectedMode.value !== mode) {
        selectedMode.value = mode
        messages.value = mode === 'simple' ? [...simpleMessages.value] : [...lawyerMessages.value]
        scrollToBottom()
    }
}

watch(() => props.userMode, (newVal) => {
    handleModeChange(newVal)
}, { immediate: false })

const autoSaveChat = async (targetSessionId?: number | null, customMessages?: any[]) => {
    if (props.isLoggedIn && (messages.value.length > 0 || customMessages)) {
        if (isSaving.value && !targetSessionId) {
            pendingSave.value = true
            return
        }
        if (!targetSessionId) isSaving.value = true
        pendingSave.value = false

        try {
            let combinedMessages = customMessages
            if (!combinedMessages) {
                // Sync current active messages to the correct mode-specific list before saving
                if (selectedMode.value === 'simple') {
                    simpleMessages.value = [...messages.value]
                } else {
                    lawyerMessages.value = [...messages.value]
                }

                combinedMessages = [
                    ...simpleMessages.value.map(m => ({ ...m, mode: 'simple' })),
                    ...lawyerMessages.value.map(m => ({ ...m, mode: 'lawyer' }))
                ].filter(m => {
                    // Don't save empty AI messages that are currently 'typing'
                    if (m.role === 'ai' && (m.isTyping || !m.text)) return m.text && m.text.trim().length > 0;
                    return true;
                })
            }

            if (combinedMessages.length === 0) {
                if (!targetSessionId) isSaving.value = false
                return
            }

            const firstMsg = combinedMessages[0]?.text || 'New Chat'
            const title = firstMsg.slice(0, 30) + (firstMsg.length > 30 ? '...' : '')
            const sessId = targetSessionId !== undefined ? targetSessionId : currentSessionId.value
            const id = await ChatService.saveChatSession(title, 'dual', combinedMessages, sessId || undefined)
            
            // Only update currentSessionId if we are saving the 'active' session
            if (!targetSessionId && id && typeof id === 'number') {
                currentSessionId.value = id
                emit('session-saved')
            }
        } catch (err: any) {
            console.error('[AutoSave] Failed:', err?.message || err)
            if (err?.message === 'Unauthorized' || err?.status === 401) emit('auth-failure')
            if (err?.message?.includes('not found') || err?.message?.includes('404')) {
                if (!targetSessionId) currentSessionId.value = null
            }
        } finally {
            if (!targetSessionId) {
                isSaving.value = false
                if (pendingSave.value && messages.value.length > 0) autoSaveChat()
            }
        }
    }
}

const clearChat = async (skipSave = false) => {
    try {
        const messagesToSave = {
            isLoggedIn: props.isLoggedIn,
            simple: [...simpleMessages.value],
            lawyer: [...lawyerMessages.value],
            sessionId: currentSessionId.value
        }
        messages.value = []
        simpleMessages.value = []
        lawyerMessages.value = []
        input.value = ''
        isTyping.value = false
        currentSessionId.value = null
        pendingSave.value = false
        localStorage.removeItem(STORAGE_KEYS.SIMPLE)
        localStorage.removeItem(STORAGE_KEYS.LAWYER)
        localStorage.removeItem(STORAGE_KEYS.SESSION_ID)

        if (typewriterInterval) {
            clearInterval(typewriterInterval)
            typewriterInterval = null
        }
        charQueue.value = []
        
        if (currentAbortController.value) {
            currentAbortController.value.abort()
            currentAbortController.value = null
        }

        if (!skipSave && messagesToSave.isLoggedIn && (messagesToSave.simple.length > 0 || messagesToSave.lawyer.length > 0)) {
            const combined = [
                ...messagesToSave.simple.map(m => ({ ...m, mode: 'simple' })),
                ...messagesToSave.lawyer.map(m => ({ ...m, mode: 'lawyer' }))
            ]
            const title = (combined[0]?.text || 'New Chat').slice(0, 30)
            ChatService.saveChatSession(title, 'dual', combined, messagesToSave.sessionId || undefined)
                .then(() => {
                    emit('session-saved')
                })
                .catch(err => console.error('[BackgroundSave] Failed:', err))
        }
    } catch (error: any) {
        console.error('Failed to reset chat:', error)
    }
}

const loadSession = (session: any) => {
    // If the session being loaded is still generating in the background, show the indicator
    isTyping.value = activeGenerations.value.has(session.id)
    currentSessionId.value = session.id
    currentStatus.value = '' // Reset status UI

    const allMsgs = session.messages.map((m: any) => ({
        id: m.id, 
        role: m.role, 
        text: m.content, 
        mode: m.mode, 
        timestamp: new Date(m.timestamp),
        ragUsed: m.ragUsed,
        isTyping: false // Force finished state for DB loads
    }))

    if (activeGenerations.value.has(session.id)) {
        const liveAiMsg = activeAiMessages.get(session.id)
        if (liveAiMsg) {
            allMsgs.push(liveAiMsg)
        }
    }

    simpleMessages.value = allMsgs.filter((m: any) => m.mode === 'simple')
    lawyerMessages.value = allMsgs.filter((m: any) => m.mode === 'lawyer')
    messages.value = selectedMode.value === 'simple' ? [...simpleMessages.value] : [...lawyerMessages.value]
    scrollToBottom(true)
}

defineExpose({ clearChat, loadSession, autoSaveChat, currentSessionId })

const isUserScrolledUp = ref(false)

const handleScroll = (e: Event) => {
    const el = e.target as HTMLElement
    // Check if the user has scrolled up more than 50px from the bottom
    isUserScrolledUp.value = el.scrollHeight - el.scrollTop - el.clientHeight > 50
}

const scrollToBottom = async (force = false) => {
    await nextTick()
    if (scrollContainer.value) {
        if (force || !isUserScrolledUp.value) {
            scrollContainer.value.scrollTop = scrollContainer.value.scrollHeight
        }
    }
}

const handleInteraction = () => {}

const sendMessage = async () => {
    const fileToUpload = pendingFile.value
    pendingFile.value = null // Clear from chatbar immediately

    const userMsg: Message = { 
        id: Date.now(), 
        role: 'user', 
        text: input.value, 
        timestamp: new Date(),
        file: fileToUpload ? { name: fileToUpload.name, type: fileToUpload.type } : undefined
    }
    messages.value.push(userMsg)
    const userQuery = input.value
    input.value = ''
    isTyping.value = true
    generatingMode.value = selectedMode.value
    // Setup abort controller for this specific request (handles both upload and generation)
    currentAbortController.value = new AbortController()

    // Handle Pending File Upload
    if (fileToUpload) {
        isUploading.value = true
        currentStatus.value = `Uploading ${fileToUpload.name}...`
        
        try {
            // Ensure session
            await autoSaveChat()
            const sessionId = currentSessionId.value
            if (!sessionId) throw new Error('Could not create session')

            const uploadData = await ChatService.uploadChatFile(fileToUpload, sessionId, currentAbortController.value.signal)
            
            // Add Analysis Message
            const summaryText = uploadData.summary || "Analysis complete."
            const analysisMsg: Message = {
                id: Date.now() + 0.5,
                role: 'ai',
                text: `### 📄 Analysis: ${fileToUpload.name}\n\n${summaryText}`,
                timestamp: new Date(),
                isTyping: false,
                mode: selectedMode.value
            }
            messages.value.push(analysisMsg)
            scrollToBottom(true)
            await autoSaveChat()

        } catch (uploadErr: any) {
            console.error('File upload failed during send:', uploadErr)
            isTyping.value = false
            isUploading.value = false
            currentStatus.value = ''
            alert('Document upload failed. Query will continue without document context.')
        } finally {
            isUploading.value = false
        }
    }

    // BUG FIX: Await initial save so currentSessionId is populated before generation starts.
    // Previously non-blocking save meant targetSessionId was always null for new chats,
    // causing the second save (after completion) to create a NEW session = duplicate history entries.
    await autoSaveChat()
    const targetSessionId = currentSessionId.value
    activeGenerations.value.add(targetSessionId)

    await nextTick()
    scrollToBottom(true)
    
    // Create the AI message object immediately so we can push chunks into it
    const aiMsg: Message = {
        id: Date.now() + 1,
        role: 'ai',
        text: '',
        displayedText: '',
        isTyping: true,
        timestamp: new Date(),
        ragUsed: false,
        mode: selectedMode.value
    }

    activeAiMessages.set(targetSessionId, aiMsg)

    // Immediately push to the active message list if we're still in the right session
    if (currentSessionId.value === targetSessionId) {
        messages.value.push(aiMsg)
        scrollToBottom(true)
    }

    // Reset character queue and start typewriter
    charQueue.value = []
    if (typewriterInterval) clearInterval(typewriterInterval)
    typewriterInterval = setInterval(() => {
        if (charQueue.value.length > 0) {
            // Speed boost: If queue is large, pop multiple characters to catch up
            const batchSize = charQueue.value.length > 50 ? 5 : (charQueue.value.length > 20 ? 3 : 1)
            
            for (let i = 0; i < batchSize; i++) {
                const chunk = charQueue.value.shift()
                if (chunk !== undefined) {
                    const proxyMsg = messages.value.find(m => m.id === aiMsg.id)
                    if (proxyMsg) {
                        proxyMsg.text += chunk
                    } else {
                        aiMsg.text += chunk
                    }
                }
            }
            
            // Auto-scroll during active generation
            if (isTyping.value && currentSessionId.value === targetSessionId) {
                scrollToBottom(true)
            }
        }
    }, 2) // Ultra-fast 2ms interval

    try {
        await ChatService.generateAIResponse(
            userQuery,
            selectedMode.value,
            targetSessionId,
            (chunk: string) => {
                // Clear status once real content starts arriving
                if (currentStatus.value) currentStatus.value = ''
                
                // Split chunk into characters for a true typewriter effect
                if (chunk) {
                    charQueue.value.push(...chunk.split(''));
                }
            },
            (metadata: any) => {
                if (metadata && metadata.ragUsed !== undefined) {
                    aiMsg.ragUsed = metadata.ragUsed
                }
            },
            (status: string) => {
                currentStatus.value = status
            },
            currentAbortController.value.signal
        )

        // Generation Finished - Wait for the typewriter queue to drain
        const checkFinished = setInterval(() => {
            if (charQueue.value.length === 0) {
                clearInterval(checkFinished)
                if (typewriterInterval) {
                    clearInterval(typewriterInterval)
                    typewriterInterval = null
                }
                
                aiMsg.isTyping = false
                activeGenerations.value.delete(targetSessionId)
                
                // Force reactivity so localStorage is updated with the full answer
                messages.value = [...messages.value]
                
                // BUG FIX: Always clear the global thinking state regardless of session
                isTyping.value = false
                generatingMode.value = null
                currentStatus.value = ''
                scrollToBottom(true)
                
                if (currentSessionId.value === targetSessionId) {
                    activeAiMessages.delete(targetSessionId)
                    autoSaveChat()
                } else {
                    activeAiMessages.delete(targetSessionId)
                    const snapshot = [
                        ...simpleMessages.value.map(m => ({ ...m, mode: 'simple' })),
                        ...lawyerMessages.value.map(m => ({ ...m, mode: 'lawyer' }))
                    ]
                    if (!snapshot.find(m => m.id === aiMsg.id)) {
                        snapshot.push({ ...aiMsg, mode: selectedMode.value })
                    }
                    autoSaveChat(targetSessionId, snapshot)
                }
            }
        }, 50)

    } catch (err: any) {
        if (err.name === 'AbortError') {
            console.log('[Chat] Generation aborted by user');
            aiMsg.isTyping = false
            activeGenerations.value.delete(targetSessionId)
            activeAiMessages.delete(targetSessionId)
            // BUG FIX: Always clear global state on abort
            isTyping.value = false
            generatingMode.value = null
            currentStatus.value = ''
            if (currentSessionId.value === targetSessionId) {
                if (!aiMsg.text || aiMsg.text.trim() === '') {
                    messages.value = messages.value.filter(m => m.id !== aiMsg.id)
                }
            }
            return; 
        }
        console.error('[Chat] AI Generation failed:', err)
        activeGenerations.value.delete(targetSessionId)
        activeAiMessages.delete(targetSessionId)
        // BUG FIX: Always clear global state on error
        isTyping.value = false
        generatingMode.value = null
        currentStatus.value = ''
        
        aiMsg.isTyping = false
        aiMsg.text = `I apologize, but I encountered an error: "${err?.message || 'Unknown error'}". Please ensure Ollama is running.`
        
        scrollToBottom(true)
    } finally {
        currentAbortController.value = null
    }
}

const stopGeneration = () => {
    if (currentAbortController.value) {
        currentAbortController.value.abort()
        currentAbortController.value = null
    }
    const targetSessionId = currentSessionId.value
    activeGenerations.value.delete(targetSessionId)
    activeAiMessages.delete(targetSessionId)
    isTyping.value = false
    generatingMode.value = null
    currentStatus.value = ''
    
    // FORCE every AI message bubble to stop its loading animation/cursor
    messages.value.forEach(m => {
        if (m.role === 'ai') {
            m.isTyping = false
        }
    })

    // Clean up empty AI bubbles that haven't received any content
    messages.value = messages.value.filter(m => !(m.role === 'ai' && (!m.text || m.text.trim() === '')))
    
    // Clear typewriter
    if (typewriterInterval) {
        clearInterval(typewriterInterval)
        typewriterInterval = null
    }
    charQueue.value = []
    
    // Explicitly auto-save the partial answer to the DB
    autoSaveChat()
}

const triggerFileUpload = () => {
    if (isUploading.value || isTyping.value) return
    fileInput.value?.click()
}

const handleFileUpload = (event: Event) => {
    const target = event.target as HTMLInputElement
    const file = target.files?.[0]
    if (!file) return

    // 1. Basic validation
    const allowedTypes = ['application/pdf', 'application/vnd.openxmlformats-officedocument.wordprocessingml.document', 'image/jpeg', 'image/png']
    if (!allowedTypes.includes(file.type)) {
        alert('Please upload a PDF, DOCX, or Image (JPG/PNG).')
        return
    }

    if (file.size > 10 * 1024 * 1024) { // 10MB limit
        alert('File size too large. Max 10MB allowed.')
        return
    }

    // Set as pending
    pendingFile.value = file
    if (target) target.value = '' // Clear input so same file can be selected again
}

const clearPendingFile = () => {
    pendingFile.value = null
}

const renderMarkdown = (text: string) => {
    return marked.parse(text || '', { breaks: true, gfm: true })
}
</script>

<template>
    <div class="chat-root">
        <!-- Messages Area -->
        <div ref="scrollContainer" @scroll="handleScroll" class="chat-scroll-area">

            <!-- Empty State with Mode Transition -->
            <transition name="fade-slide-up" mode="out-in">
                <div v-if="messages.length === 0" :key="selectedMode" class="chat-empty-state">
                    <div class="chat-empty-logo-wrapper">
                        <img src="../assets/logo.png" alt="AI Legal Assistant Logo" class="chat-empty-logo" />
                    </div>
                    <h3 class="chat-empty-title">AI Legal Assistant</h3>
                    <div class="flex items-center gap-2 mt-2 px-3 py-1 bg-slate-100 rounded-full border border-slate-200 shadow-sm">
                        <component :is="selectedMode === 'simple' ? UserGroupIcon : ScaleIcon" class="size-3.5 text-slate-600" />
                        <span class="text-xs font-bold text-slate-600 uppercase tracking-wider">
                            {{ selectedMode === 'simple' ? 'Simple Mode Active' : 'Lawyer Mode Active' }}
                        </span>
                    </div>
                    <p class="chat-empty-subtitle mt-4">
                        {{ selectedMode === 'simple' ? 'Get easy-to-understand explanations of legal terms and processes.' : 'Professional legal analysis with detailed citations and technical grounding.' }}
                    </p>
                </div>
            </transition>

            <!-- Chat Messages -->
            <div v-for="msg in messages" :key="msg.id"
                class="chat-message-row"
                :class="msg.role === 'user' ? 'justify-end' : 'justify-start'"
            >
                <div class="chat-message-content-wrapper"
                    :class="msg.role === 'user' ? 'flex-row-reverse' : 'flex-row'">

                    <!-- Avatar -->
                    <div class="chat-avatar"
                        :class="msg.role === 'user' ? 'chat-avatar-user' : 'chat-avatar-ai'">
                        <UserIcon v-if="msg.role === 'user'" class="size-5" />
                        <SparklesIcon v-else class="size-5" />
                    </div>

                    <!-- Bubble -->
                    <div class="space-y-1">
                        <div class="chat-bubble"
                            :class="msg.role === 'user' ? 'chat-bubble-user' : 'chat-bubble-ai'">
                            <div v-if="msg.file" class="message-file-attachment">
                                <div class="file-icon-wrapper">
                                    <DocumentArrowUpIcon class="size-5" />
                                </div>
                                <div class="file-info">
                                    <div class="file-name">{{ msg.file.name }}</div>
                                    <div class="file-meta">Document Attached</div>
                                </div>
                            </div>
                            <div v-if="msg.role === 'ai'" class="ai-message-text markdown-content">
                                <template v-if="msg.isTyping">
                                    <!-- LOADING STATE: Show bouncing dots if no text has arrived yet -->
                                    <div v-if="msg.text === ''" class="flex items-center gap-2 py-1">
                                        <div class="flex gap-1.5 px-1">
                                            <div class="size-1.5 bg-slate-400 rounded-full animate-bounce"></div>
                                            <div class="size-1.5 bg-slate-400 rounded-full animate-bounce [animation-delay:0.2s]"></div>
                                            <div class="size-1.5 bg-slate-400 rounded-full animate-bounce [animation-delay:0.4s]"></div>
                                        </div>
                                        <span v-if="currentStatus" class="text-xs text-slate-400 font-medium animate-pulse ml-1">
                                            {{ currentStatus }}
                                        </span>
                                    </div>
                                    <div v-else>
                                        <div v-html="renderMarkdown(msg.text)"></div>
                                        <span class="typing-cursor"></span>
                                    </div>
                                </template>
                                <template v-else>
                                    <div v-html="renderMarkdown(msg.text)"></div>
                                </template>
                            </div>
                            <p v-else>{{ msg.text }}</p>
                        </div>
                        <span class="chat-timestamp"
                            :class="msg.role === 'user' ? 'text-right' : 'text-left'">
                            {{ msg.timestamp.toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' }) }}
                        </span>
                    </div>
                </div>
            </div>

            <!-- Typing Indicator (Only show if we are 'thinking' and haven't displayed an AI bubble yet) -->
            <div v-if="isTyping && generatingMode === selectedMode && !messages.some(m => m.role === 'ai' && m.isTyping)" class="typing-indicator-wrapper">
                <div class="typing-indicator-box">
                    <div class="typing-dot"></div>
                    <div class="typing-dot delay-75"></div>
                    <div class="typing-dot delay-150"></div>
                </div>
            </div>
        </div>

        <!-- Input Area -->
        <div class="chat-input-area">
            <div class="chat-input-container">

                <!-- Mode + KB button row -->
                <div class="input-top-bar">
                    <div class="mode-selection-wrapper">
                        <div class="mode-toggle-group">
                            <!-- Animated Slider -->
                            <div 
                                class="absolute inset-y-1 transition-all duration-300 ease-in-out bg-white rounded-md shadow-sm"
                                :style="{ 
                                    left: selectedMode === 'simple' ? '4px' : 'calc(50% + 2px)', 
                                    width: 'calc(50% - 6px)' 
                                }"
                            ></div>

                            <button
                                @click="handleModeChange('simple')"
                                class="mode-toggle-btn"
                                :class="selectedMode === 'simple' ? 'text-slate-900' : 'text-slate-500 hover:text-slate-700'"
                            >
                                <UserGroupIcon class="size-4" />
                                Simple Mode
                            </button>
                            <button
                                @click="handleModeChange('lawyer')"
                                class="mode-toggle-btn"
                                :class="selectedMode === 'lawyer' ? 'text-slate-900' : 'text-slate-500 hover:text-slate-700'"
                            >
                                <ScaleIcon class="size-4" />
                                Lawyer Mode
                            </button>
                        </div>
                    </div>
                </div>


                <!-- Input Box -->
                <div class="chat-input-wrapper group">
                    <!-- Pending File Pill -->
                    <div v-if="pendingFile" class="pending-file-pill">
                        <DocumentArrowUpIcon class="size-4" />
                        <span class="truncate max-w-[150px]">{{ pendingFile.name }}</span>
                        <button @click="clearPendingFile" class="hover:text-red-500">
                            <XMarkIcon class="size-3.5" />
                        </button>
                    </div>

                    <input
                        id="chat-input"
                        name="chat-input"
                        v-model="input"
                        @keyup.enter="isTyping || isUploading ? null : sendMessage()"
                        @input="handleInteraction"
                        type="text"
                        :placeholder="isUploading ? 'Analyzing document...' : (isTyping ? 'AI is thinking...' : 'Describe your legal situation...')"
                        class="chat-input-field"
                        :disabled="isTyping || isUploading"
                    />
                    
                    <div class="flex items-center gap-1.5 pr-2 py-1">
                        <!-- File Upload Trigger -->
                        <button 
                            @click="triggerFileUpload"
                            class="p-2 text-slate-400 hover:text-slate-600 transition-colors disabled:opacity-50"
                            :disabled="isTyping || isUploading"
                            title="Upload PDF, DOCX or Image"
                        >
                            <ArrowPathIcon v-if="isUploading" class="size-5 animate-spin" />
                            <PaperClipIcon v-else class="size-5" />
                        </button>

                        <input 
                            type="file" 
                            ref="fileInput" 
                            class="hidden" 
                            accept=".pdf,.docx,.jpg,.jpeg,.png"
                            @change="handleFileUpload"
                        />

                        <button
                            v-if="isTyping"
                            @click="stopGeneration"
                            class="btn-send-message !bg-slate-900 hover:!bg-black"
                            title="Stop generation"
                        >
                            <StopIcon class="size-5" />
                        </button>
                        <button
                            v-else
                            @click="sendMessage"
                            class="btn-send-message"
                            :disabled="!input.trim() && !pendingFile"
                            title="Send message"
                        >
                            <PaperAirplaneIcon class="size-5" />
                        </button>
                    </div>
                </div>

                <p class="disclaimer-text">
                    AI generated legal information is for educational purposes only.
                </p>
            </div>
        </div>

    </div>
</template>

<style scoped>
/* Mode Switch Transition (Empty State) */
.fade-slide-up-enter-active,
.fade-slide-up-leave-active {
    transition: all 0.4s cubic-bezier(0.4, 0, 0.2, 1);
}

.fade-slide-up-enter-from {
    opacity: 0;
    transform: translateY(20px) scale(0.98);
}

.fade-slide-up-leave-to {
    opacity: 0;
    transform: translateY(-20px) scale(0.98);
}
</style>
