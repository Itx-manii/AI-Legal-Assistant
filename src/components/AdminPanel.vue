<script setup lang="ts">
import { ref, onMounted, computed } from 'vue'
import { DocumentTextIcon, TrashIcon, ArrowUpTrayIcon, DocumentDuplicateIcon, UsersIcon, ShieldCheckIcon, LockClosedIcon, LockOpenIcon, MagnifyingGlassIcon, ArrowPathIcon, XMarkIcon } from '@heroicons/vue/24/outline'
import RagService from '../services/rag.service'
import AdminService from '../services/admin.service'
import AuthService from '../services/auth.service'


// Knowledge Base state
const documents = ref<string[]>([])
const loading = ref(true)
const searchQuery = ref('')

const filteredDocuments = computed(() => {
    let list = [...documents.value]
    
    // Search filter
    if (searchQuery.value.trim()) {
        const query = searchQuery.value.toLowerCase()
        list = list.filter(doc => doc.toLowerCase().includes(query))
    }
    
    // Robust case-insensitive sorting (A-Z)
    return list.sort((a, b) => a.toLowerCase().localeCompare(b.toLowerCase()))
})

// User Management state
const users = ref<any[]>([])
const usersLoading = ref(true)
const currentUserId = computed(() => AuthService.getCurrentUser()?.id)
const isSuperAdmin = computed(() => AuthService.getCurrentUser()?.email === 'naumantariq805@gmail.com')
const admins = computed(() => users.value.filter(u => u.role === 'ROLE_ADMIN'))
const normalUsers = computed(() => users.value.filter(u => u.role === 'ROLE_USER'))

// Tabs state
const activeTab = ref<'knowledge-base' | 'users'>('knowledge-base')

// Upload state
const fileInput = ref<HTMLInputElement | null>(null)
const selectedFile = ref<File | null>(null)
const uploadProgress = ref(0)
const processingProgress = ref(0)
const uploadStatus = ref<'idle' | 'uploading' | 'success' | 'error'>('idle')
const uploadMessage = ref('')
const isDragging = ref(false)

const loadDocuments = async () => {
    try {
        loading.value = true
        documents.value = await RagService.listDocuments()
    } catch (err) {
        console.error("Failed to load documents", err)
    } finally {
        loading.value = false
    }
}

const loadUsers = async () => {
    try {
        usersLoading.value = true
        users.value = await AdminService.getUsers()
    } catch (err) {
        console.error("Failed to load users", err)
    } finally {
        usersLoading.value = false
    }
}

const toggleRole = async (user: any) => {
    if (user.isUpdating) return;
    if (user.id === currentUserId.value) return; // Cannot change your own role

    const originalRole = user.role
    const newRole = user.role === 'ROLE_ADMIN' ? 'ROLE_USER' : 'ROLE_ADMIN'
    
    // Optimistic UI update
    user.role = newRole
    user.isUpdating = true

    try {
        await AdminService.updateUserRole(user.id, newRole)
    } catch (err) {
        // Revert on failure
        user.role = originalRole
        const message = err instanceof Error ? err.message : String(err)
        alert('Failed to update role: ' + message)
    } finally {
        user.isUpdating = false
    }
}

const toggleBlock = async (user: any) => {
    if (user.isUpdating) return;
    if (user.id === currentUserId.value) return;

    const originalStatus = user.blocked
    const newStatus = !user.blocked
    
    if (newStatus && !confirm(`Are you sure you want to block ${user.username}? They will lose all access immediately.`)) return;

    // Optimistic UI
    user.blocked = newStatus
    user.isUpdating = true

    try {
        await AdminService.updateUserBlockStatus(user.id, newStatus)
    } catch (err) {
        user.blocked = originalStatus
        const message = err instanceof Error ? err.message : String(err)
        alert('Failed to update block status: ' + message)
    } finally {
        user.isUpdating = false
    }
}

const deleteUser = async (user: any) => {
    if (user.id === currentUserId.value) return;
    
    const confirmMessage = `WARNING: Are you sure you want to PERMANENTLY DELETE ${user.username}? \n\nThis will remove all their chat history and account data. This action CANNOT be undone.`
    if (!confirm(confirmMessage)) return;

    user.isUpdating = true
    try {
        await AdminService.deleteUser(user.id)
        // Remove from list
        users.value = users.value.filter(u => u.id !== user.id)
    } catch (err) {
        const message = err instanceof Error ? err.message : String(err)
        alert('Failed to delete user: ' + message)
    } finally {
        user.isUpdating = false
    }
}

onMounted(() => {
    loadDocuments()
    loadUsers()
})

const handleFileSelect = (e: Event) => {
    const target = e.target as HTMLInputElement
    if (target.files && target.files.length > 0) {
        selectedFile.value = target.files.item(0) as File
        uploadStatus.value = 'idle'
    }
}

const clearSelection = () => {
    selectedFile.value = null
    uploadStatus.value = 'idle'
    uploadMessage.value = ''
    if (fileInput.value) fileInput.value.value = ''
}

const triggerFileInput = () => {
    fileInput.value?.click()
}

const onDragOver = (e: DragEvent) => {
    e.preventDefault()
    isDragging.value = true
}

const onDragLeave = () => {
    isDragging.value = false
}

const onDrop = (e: DragEvent) => {
    e.preventDefault()
    isDragging.value = false
    if (e.dataTransfer?.files && e.dataTransfer.files.length > 0) {
        selectedFile.value = e.dataTransfer.files.item(0) as File
        uploadStatus.value = 'idle'
    }
}

const uploadFile = async () => {
    if (!selectedFile.value) return

    uploadStatus.value = 'uploading'
    uploadProgress.value = 0
    processingProgress.value = 0
    uploadMessage.value = ''
    
    const fileToUpload = selectedFile.value;

    let progressInterval = setInterval(async () => {
        if (uploadProgress.value >= 100 && uploadStatus.value === 'uploading') {
            // Use the file name for tracking progress
            processingProgress.value = await RagService.getIngestionProgress(fileToUpload.name);
        }
    }, 1000);

    try {
        const res = await RagService.uploadDocument(fileToUpload, (pct) => {
            uploadProgress.value = pct
        })
        
        clearInterval(progressInterval);
        uploadStatus.value = 'success'
        uploadMessage.value = `Successfully ingested ${res.chunks} chunks as "${res.filename || fileToUpload.name}".`
        selectedFile.value = null
        if (fileInput.value) fileInput.value.value = ''
        
        // Clear search and reload
        searchQuery.value = ''
        await loadDocuments()
        uploadStatus.value = 'success'
        selectedFile.value = null
        if (fileInput.value) fileInput.value.value = ''
        
        await loadDocuments()
    } catch (err: any) {
        uploadStatus.value = 'error'
        uploadMessage.value = err.message || 'Upload failed'
    } finally {
        clearInterval(progressInterval);
    }
}

const deleteDoc = async (filename: string) => {
    if (!confirm(`Are you sure you want to delete ${filename}?`)) return
    
    try {
        await RagService.deleteDocument(filename)
        await loadDocuments()
    } catch (err) {
        alert("Failed to delete document: " + err)
    }
}
</script>

<template>
  <div class="admin-panel">
    <div class="max-w-5xl mx-auto px-4 md:px-8 space-y-8 py-8 pt-10">
      
      <!-- Top header -->
      <div class="flex items-center justify-between pb-6">
        <div class="flex items-center gap-4">
          <div class="bg-slate-700/30 p-3 rounded-xl border border-slate-600/30">
            <ShieldCheckIcon class="w-8 h-8 text-slate-400" />
          </div>
          <div>
            <h2 class="text-3xl font-bold text-slate-200">
              Admin Control Center
            </h2>
            <p class="text-slate-400 mt-1">Manage users, access controls, and knowledge base files.</p>
          </div>
        </div>
      </div>

      <!-- Tabs (Segmented Control style with Animation) -->
      <div class="relative flex items-center p-1.5 bg-slate-900/60 backdrop-blur-md rounded-2xl border border-white/5 mb-8 w-[450px] shadow-2xl">
        <!-- Animated Background Slider -->
        <div 
          class="absolute inset-y-1.5 transition-all duration-500 cubic-bezier(0.4, 0, 0.2, 1) bg-slate-700 rounded-xl shadow-[0_0_20px_rgba(0,0,0,0.4)] ring-1 ring-white/10"
          :style="{ 
            left: activeTab === 'knowledge-base' ? '6px' : 'calc(50% + 2px)',
            width: 'calc(50% - 8px)'
          }"
        ></div>

        <button 
          @click="activeTab = 'knowledge-base'"
          class="relative z-10 flex-1 px-6 py-2.5 text-sm font-semibold transition-colors duration-300 rounded-xl flex items-center justify-center gap-2.5"
          :class="activeTab === 'knowledge-base' ? 'text-white' : 'text-slate-500 hover:text-slate-300'"
        >
          <DocumentTextIcon class="w-5 h-5" />
          Documentation
        </button>
        <button 
          @click="activeTab = 'users'"
          class="relative z-10 flex-1 px-6 py-2.5 text-sm font-semibold transition-colors duration-300 rounded-xl flex items-center justify-center gap-2.5"
          :class="activeTab === 'users' ? 'text-white' : 'text-slate-500 hover:text-slate-300'"
        >
          <UsersIcon class="w-5 h-5" />
          User Access Control
        </button>
      </div>

      <div v-show="activeTab === 'knowledge-base'" class="grid grid-cols-1 lg:grid-cols-3 gap-8">
        
        <!-- Upload Section -->
        <div class="lg:col-span-1 space-y-6">
          <div 
            class="upload-card bg-slate-900/50 backdrop-blur-xl border border-white/5 rounded-2xl p-6 relative overflow-hidden transition-all"
            :class="{ 'border-slate-500/50 bg-slate-800/30': isDragging }"
            @dragover="onDragOver"
            @dragleave="onDragLeave"
            @drop="onDrop"
          >
            <!-- Decorative gradient -->
            <div class="absolute top-0 right-0 w-32 h-32 bg-slate-500/5 blur-3xl rounded-full -mr-16 -mt-16 pointer-events-none"></div>

            <h3 class="text-lg font-medium text-slate-200 mb-4 flex items-center gap-2">
              <ArrowUpTrayIcon class="w-5 h-5 text-slate-400" />
              Upload Document
            </h3>

            <!-- Dropzone -->
            <div 
              @click="triggerFileInput"
              class="border-2 border-dashed rounded-xl p-8 text-center cursor-pointer transition-colors group relative"
              :class="isDragging ? 'border-slate-500 bg-slate-700/10' : 'border-slate-700 hover:border-slate-500/50 hover:bg-slate-800/50'"
            >
              <!-- Cancel Selection Button (Higher, near border, premium style) -->
              <button 
                v-if="selectedFile"
                @click.stop="clearSelection"
                class="absolute top-3 right-3 p-1.5 rounded-full bg-slate-900/60 backdrop-blur-md border border-white/10 text-slate-400 hover:text-red-400 hover:border-red-500/50 hover:bg-red-500/10 transition-all duration-300 z-30 shadow-2xl hover:scale-110 active:scale-95"
                title="Cancel Selection"
              >
                <XMarkIcon class="w-4 h-4" />
              </button>

              <input 
                ref="fileInput" 
                type="file" 
                class="hidden" 
                accept=".txt,.pdf,.docx" 
                @change="handleFileSelect"
              />
              
              <div v-if="!selectedFile" class="space-y-3">
                <div class="bg-slate-800 w-12 h-12 rounded-full flex items-center justify-center mx-auto group-hover:scale-110 transition-transform">
                  <ArrowUpTrayIcon class="w-6 h-6 text-slate-400 group-hover:text-slate-300" />
                </div>
                <div>
                  <p class="text-sm font-medium text-slate-300">Click to upload or drag and drop</p>
                  <p class="text-xs text-slate-500 mt-1">PDF, DOCX, TXT up to 10MB</p>
                </div>
              </div>
              
              <div v-else class="space-y-3">
                <div class="bg-slate-700/40 w-12 h-12 rounded-full flex items-center justify-center mx-auto border border-slate-600/40">
                  <DocumentTextIcon class="w-6 h-6 text-slate-400" />
                </div>
                <p class="text-sm font-medium text-slate-300 truncate px-2">{{ selectedFile.name }}</p>
                <p class="text-xs text-slate-400">{{ (selectedFile.size / 1024 / 1024).toFixed(2) }} MB</p>
              </div>
            </div>


            <!-- Upload Action -->
            <div class="mt-6">
              <button 
                @click="uploadFile"
                :disabled="!selectedFile || uploadStatus === 'uploading'"
                class="w-full flex items-center justify-center gap-2 py-3 px-4 bg-slate-700 hover:bg-slate-600 disabled:opacity-50 disabled:cursor-not-allowed text-white font-medium rounded-xl transition-colors"
                :class="{'pointer-events-none': uploadStatus === 'uploading'}"
              >
                <span v-if="uploadStatus !== 'uploading'">Upload to Documentation</span>
                <span v-else-if="uploadProgress < 100" class="animate-pulse">Uploading {{ uploadProgress }}%...</span>
                <span v-else class="animate-pulse">Processing AI Embeddings ({{ processingProgress }}%)...</span>
              </button>

              <!-- Progress Bar -->
              <div v-if="uploadStatus === 'uploading'" class="w-full bg-slate-800 rounded-full h-1.5 mt-4 overflow-hidden relative">
                <div v-if="uploadProgress < 100" class="bg-slate-400 h-1.5 transition-all duration-300" :style="{ width: uploadProgress + '%' }"></div>
                <!-- Embeddings Processing Pulse/Progress -->
                <div v-else class="bg-slate-400 h-1.5 transition-all duration-500 will-change-transform" :style="{ width: Math.max(5, processingProgress) + '%' }"></div>
              </div>

              <!-- Messages -->
              <div v-if="uploadStatus === 'success'" class="mt-4 p-3 bg-emerald-500/10 border border-emerald-500/20 text-emerald-400 text-sm rounded-lg text-center">
                {{ uploadMessage }}
              </div>
              <div v-if="uploadStatus === 'error'" class="mt-4 p-3 bg-red-500/10 border border-red-500/20 text-red-400 text-sm rounded-lg text-center">
                {{ uploadMessage }}
              </div>
            </div>
          </div>
        </div>

        <!-- Document List Section -->
        <div class="lg:col-span-2 space-y-6">
          <div class="bg-slate-900/50 backdrop-blur-xl border border-white/5 rounded-2xl overflow-hidden flex flex-col">
            <div class="p-6 border-b border-white/5 flex justify-between items-center bg-slate-800/20">
              <h3 class="text-lg font-medium text-slate-200 flex items-center gap-2">
                <DocumentDuplicateIcon class="w-5 h-5 text-slate-400" />
                Active Documentation
              </h3>
              <div class="flex items-center gap-4">
                <span class="text-xs font-semibold bg-slate-700/50 text-slate-300 px-3 py-1 rounded-full border border-slate-600/50">
                  {{ documents.length }} embedded
                </span>
                <button 
                  @click="loadDocuments" 
                  class="p-1.5 rounded-lg hover:bg-slate-700/50 text-slate-400 hover:text-slate-200 transition-all active:scale-95"
                  title="Refresh List"
                  :disabled="loading"
                >
                  <ArrowPathIcon class="w-5 h-5" :class="{ 'animate-spin': loading }" />
                </button>
              </div>
            </div>
            
            <!-- Search Bar -->
            <div class="px-6 py-4 bg-slate-800/10 border-b border-white/5">
              <div class="relative group">
                <MagnifyingGlassIcon class="w-5 h-5 absolute left-3 top-1/2 -translate-y-1/2 text-slate-500 group-focus-within:text-slate-300 transition-colors" />
                <input 
                  v-model="searchQuery"
                  type="text" 
                  placeholder="Search Documentation by filename..." 
                  class="w-full bg-slate-900/40 border border-white/5 rounded-xl py-2.5 pl-10 pr-4 text-sm text-slate-200 placeholder:text-slate-600 focus:outline-none focus:ring-1 focus:ring-slate-500/50 transition-all"
                />
              </div>
            </div>

            <div class="p-4 overflow-auto max-h-[500px] custom-scrollbar custom-scrollbar-dark">
              <div v-if="loading" class="flex justify-center py-12">
                <div class="animate-spin rounded-full h-8 w-8 border-b-2 border-slate-500"></div>
              </div>
              
              <div v-else-if="documents.length === 0" class="text-center py-16 text-slate-500">
                <DocumentTextIcon class="w-12 h-12 mx-auto text-slate-700 mb-3" />
                <p>No documents found.</p>
                <p class="text-sm mt-1">Upload a document to train the AI.</p>
              </div>

              <div v-else class="space-y-3">
                <div 
                  v-for="doc in filteredDocuments" 
                  :key="doc"
                  class="group flex items-center justify-between p-4 rounded-xl bg-slate-800/40 border border-transparent hover:border-white/10 hover:bg-slate-800/60 transition-colors"
                >
                  <div class="flex items-center gap-4 overflow-hidden">
                    <div class="bg-slate-700/50 p-2 rounded-lg text-slate-400 group-hover:text-slate-300 transition-colors shrink-0">
                      <DocumentTextIcon class="w-5 h-5" />
                    </div>
                    <span class="text-slate-300 font-medium truncate" :title="doc || 'Unnamed Document'">
                      {{ doc && doc.trim() ? doc : '[Unnamed Document / Hidden Name]' }}
                    </span>
                  </div>
                  
                  <button 
                    @click="deleteDoc(doc)"
                    class="p-2 text-slate-500 hover:text-red-400 hover:bg-red-400/10 rounded-lg transition-colors opacity-0 group-hover:opacity-100"
                    title="Delete Document"
                  >
                    <TrashIcon class="w-5 h-5" />
                  </button>
                </div>
              </div>
            </div>
          </div>
        </div>
      </div>

      <div v-show="activeTab === 'users'" class="grid grid-cols-1 gap-8">
          <!-- User Management Section -->
          <div class="bg-slate-900/50 backdrop-blur-xl border border-white/5 rounded-2xl overflow-hidden flex flex-col max-w-5xl mx-auto w-full">
            <div class="p-6 border-b border-white/5 flex justify-between items-center bg-slate-800/20">
              <h3 class="text-lg font-medium text-slate-200 flex items-center gap-2">
                <UsersIcon class="w-5 h-5 text-fuchsia-400" />
                User Access Control
              </h3>
              <span class="text-xs font-semibold bg-fuchsia-500/20 text-fuchsia-300 px-3 py-1 rounded-full border border-fuchsia-500/20">
                {{ users.length }} registered
              </span>
            </div>
            
            <div class="p-4 overflow-auto max-h-[600px] custom-scrollbar custom-scrollbar-dark">
              <div v-if="usersLoading" class="flex justify-center py-12">
                <div class="animate-spin rounded-full h-8 w-8 border-b-2 border-fuchsia-500"></div>
              </div>
              
              <div v-else-if="users.length === 0" class="text-center py-16 text-slate-500">
                <UsersIcon class="w-12 h-12 mx-auto text-slate-700 mb-3" />
                <p>No users found.</p>
              </div>

              <div v-else class="space-y-8">
                <!-- Administrators Section -->
                <div>
                  <div class="flex items-center gap-2 mb-4 px-2">
                    <ShieldCheckIcon class="w-5 h-5 text-emerald-400" />
                    <h4 class="text-sm font-semibold text-slate-300 uppercase tracking-wider">System Administrators</h4>
                    <span class="ml-auto text-xs bg-emerald-500/10 text-emerald-400 px-2 py-0.5 rounded-full border border-emerald-500/20">
                      {{ admins.length }}
                    </span>
                  </div>
                  
                  <div class="space-y-3">
                    <div 
                      v-for="user in admins" 
                      :key="user.id"
                      class="group flex flex-col sm:flex-row items-start sm:items-center justify-between p-4 rounded-xl bg-slate-800/40 border border-slate-700/50 hover:bg-slate-800/60 transition-colors gap-4"
                    >
                      <div class="flex items-center gap-4 overflow-hidden w-full sm:w-auto">
                        <img v-if="user.picture" :src="user.picture" class="w-10 h-10 rounded-full border border-slate-600 shrink-0" referrerpolicy="no-referrer" />
                        <div v-else class="w-10 h-10 rounded-full bg-slate-700/50 flex items-center justify-center shrink-0 border border-slate-600">
                          <span class="text-slate-300 font-medium">{{ user.username?.charAt(0)?.toUpperCase() || 'U' }}</span>
                        </div>
                        <div class="overflow-hidden">
                          <div class="flex items-center gap-2">
                            <span class="text-slate-200 font-medium truncate">{{ user.username }}</span>
                            <span v-if="user.id === currentUserId" class="text-[10px] uppercase tracking-wider font-bold px-2 py-0.5 rounded-full bg-emerald-500/20 text-emerald-300 border border-emerald-500/30">
                              You
                            </span>
                            <span v-if="user.blocked" class="text-[10px] uppercase tracking-wider font-bold px-2 py-0.5 rounded-full bg-red-500/20 text-red-400 border border-red-500/30">
                              Blocked
                            </span>
                          </div>
                          <span class="text-slate-400 text-xs truncate block" :title="user.email">{{ user.email }}</span>
                        </div>
                      </div>
                      
                      <div class="flex items-center w-full sm:w-auto justify-end shrink-0 gap-2">
                        <span
                          v-if="user.id === currentUserId || user.email === 'naumantariq805@gmail.com' || !isSuperAdmin"
                          class="px-4 py-2 text-sm font-medium rounded-lg border bg-slate-800/30 text-slate-500 border-slate-700 cursor-not-allowed flex items-center gap-2"
                          :title="!isSuperAdmin ? 'Only the Super Admin can manage users' : 'This account is permanently protected'"
                        >
                          <LockClosedIcon class="w-4 h-4" /> {{ !isSuperAdmin ? 'Read-only' : 'Protected' }}
                        </span>
                        <div v-else class="inline-flex rounded-lg shadow-sm border border-slate-700/50 overflow-hidden">
                          <button 
                            @click="toggleBlock(user)"
                            :disabled="user.isUpdating"
                            class="p-2.5 text-sm font-medium transition-all flex items-center justify-center shrink-0 border-r border-slate-700/50"
                            :class="[
                              user.blocked 
                                ? 'bg-red-500/10 text-red-400 hover:bg-red-500/20' 
                                : 'bg-slate-800/40 text-slate-400 hover:bg-slate-700/60 hover:text-white',
                              { 'opacity-50 cursor-not-allowed': user.isUpdating }
                            ]"
                            :title="user.blocked ? 'Unblock User' : 'Block User'"
                          >
                            <LockOpenIcon v-if="user.blocked" class="w-5 h-5" />
                            <LockClosedIcon v-else class="w-5 h-5" />
                          </button>

                          <button 
                            @click="toggleRole(user)"
                            :disabled="user.isUpdating"
                            class="px-4 py-2 text-xs font-bold uppercase tracking-wider transition-colors flex items-center justify-center gap-2 shrink-0 border-r border-slate-700/50"
                            :class="[
                              'bg-slate-800/60 text-slate-300 hover:bg-slate-700 hover:text-white',
                              { 'opacity-50 cursor-not-allowed': user.isUpdating }
                            ]"
                          >
                            <div v-if="user.isUpdating" class="w-3 h-3 border-2 border-current border-t-transparent rounded-full animate-spin"></div>
                            Revoke Admin
                          </button>

                          <button 
                            @click="deleteUser(user)"
                            :disabled="user.isUpdating"
                            class="p-2.5 text-sm font-medium transition-all text-slate-500 hover:text-red-400 hover:bg-red-400/10 shrink-0"
                            :class="{ 'opacity-50 cursor-not-allowed': user.isUpdating }"
                            title="Permanently Delete User"
                          >
                            <TrashIcon class="w-5 h-5" />
                          </button>
                        </div>
                      </div>
                    </div>
                  </div>
                </div>

                <!-- Standard Users Section -->
                <div>
                  <div class="flex items-center gap-2 mb-4 px-2">
                    <UsersIcon class="w-5 h-5 text-slate-400" />
                    <h4 class="text-sm font-semibold text-slate-300 uppercase tracking-wider">Standard Users</h4>
                    <span class="ml-auto text-xs bg-slate-700 text-slate-400 px-2 py-0.5 rounded-full border border-slate-600">
                      {{ normalUsers.length }}
                    </span>
                  </div>

                  <div class="space-y-3">
                    <div v-if="normalUsers.length === 0" class="text-center py-8 rounded-xl border border-dashed border-slate-800 text-slate-600 text-sm">
                      No standard users found.
                    </div>
                    <div 
                      v-for="user in normalUsers" 
                      :key="user.id"
                      class="group flex flex-col sm:flex-row items-start sm:items-center justify-between p-4 rounded-xl bg-slate-800/20 border border-slate-700/30 hover:border-slate-600/50 hover:bg-slate-800/40 transition-colors gap-4"
                    >
                      <div class="flex items-center gap-4 overflow-hidden w-full sm:w-auto">
                        <img v-if="user.picture" :src="user.picture" class="w-10 h-10 rounded-full border border-slate-600 shrink-0" referrerpolicy="no-referrer" />
                        <div v-else class="w-10 h-10 rounded-full bg-slate-700/50 flex items-center justify-center shrink-0 border border-slate-600">
                          <span class="text-slate-300 font-medium">{{ user.username?.charAt(0)?.toUpperCase() || 'U' }}</span>
                        </div>
                        <div class="overflow-hidden">
                          <div class="flex items-center gap-2">
                            <span class="text-slate-200 font-medium truncate">{{ user.username }}</span>
                            <span v-if="user.blocked" class="text-[10px] uppercase tracking-wider font-bold px-2 py-0.5 rounded-full bg-red-500/20 text-red-400 border border-red-500/30">
                              Blocked
                            </span>
                          </div>
                          <span class="text-slate-400 text-xs truncate block" :title="user.email">{{ user.email }}</span>
                        </div>
                      </div>
                      
                      <div class="flex items-center w-full sm:w-auto justify-end shrink-0 gap-2">
                        <span
                          v-if="user.email === 'naumantariq805@gmail.com' || !isSuperAdmin"
                          class="px-4 py-2 text-sm font-medium rounded-lg border bg-slate-800/30 text-slate-500 border-slate-700 cursor-not-allowed flex items-center gap-2"
                          :title="!isSuperAdmin ? 'Only the Super Admin can manage users' : 'This account is permanently protected'"
                        >
                          <LockClosedIcon class="w-4 h-4" /> {{ !isSuperAdmin ? 'Read-only' : 'Protected' }}
                        </span>
                        <div v-else class="inline-flex rounded-lg shadow-sm border border-slate-700/50 overflow-hidden">
                          <button 
                            @click="toggleBlock(user)"
                            :disabled="user.isUpdating"
                            class="p-2.5 text-sm font-medium transition-all flex items-center justify-center shrink-0 border-r border-slate-700/50"
                            :class="[
                              user.blocked 
                                ? 'bg-red-500/10 text-red-400 hover:bg-red-500/20' 
                                : 'bg-slate-800/40 text-slate-400 hover:bg-slate-700/60 hover:text-white',
                              { 'opacity-50 cursor-not-allowed': user.isUpdating }
                            ]"
                            :title="user.blocked ? 'Unblock User' : 'Block User'"
                          >
                            <LockOpenIcon v-if="user.blocked" class="w-5 h-5" />
                            <LockClosedIcon v-else class="w-5 h-5" />
                          </button>

                          <button 
                            @click="toggleRole(user)"
                            :disabled="user.isUpdating"
                            class="px-4 py-2 text-xs font-bold uppercase tracking-wider transition-colors flex items-center justify-center gap-2 shrink-0 border-r border-slate-700/50"
                            :class="[
                              'bg-slate-800/20 text-slate-400 hover:bg-slate-700/50 hover:text-white',
                              { 'opacity-50 cursor-not-allowed': user.isUpdating }
                            ]"
                          >
                            <div v-if="user.isUpdating" class="w-3 h-3 border-2 border-current border-t-transparent rounded-full animate-spin"></div>
                            Assign Admin
                          </button>

                          <button 
                            @click="deleteUser(user)"
                            :disabled="user.isUpdating"
                            class="p-2.5 text-sm font-medium transition-all text-slate-500 hover:text-red-400 hover:bg-red-400/10 shrink-0"
                            :class="{ 'opacity-50 cursor-not-allowed': user.isUpdating }"
                            title="Permanently Delete User"
                          >
                            <TrashIcon class="w-5 h-5" />
                          </button>
                        </div>
                      </div>
                    </div>
                  </div>
                </div>
              </div>
            </div>
          </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.admin-panel {
  width: 100%;
  min-height: 100vh;
  background-color: #0A101E;
}
</style>
