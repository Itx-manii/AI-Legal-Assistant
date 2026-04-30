<script setup lang="ts">
import { ref } from 'vue'
import { XMarkIcon, ArrowRightOnRectangleIcon, ArrowPathIcon } from '@heroicons/vue/24/outline'

defineProps<{
    user?: any
}>()

const emit = defineEmits(['close', 'confirm'])
const isLoggingOut = ref(false)

const handleConfirm = () => {
    isLoggingOut.value = true
    // Deliberate delay to show premium logout animation as requested by user
    setTimeout(() => {
        emit('confirm')
    }, 1500)
}
</script>

<template>
  <div class="modal-overlay" @click.self="!isLoggingOut && emit('close')">
    <div class="simple-modal-container" :class="{ 'modal-shaking': isLoggingOut }">
      <div class="modal-header">
        <button v-if="!isLoggingOut" @click="emit('close')" class="close-btn" aria-label="Close">
          <XMarkIcon class="size-5" />
        </button>
      </div>
      
      <div class="modal-body">
        <div class="icon-circle" :class="{ 'animate-pulse bg-indigo-500/20': isLoggingOut }">
          <ArrowPathIcon v-if="isLoggingOut" class="size-6 animate-spin" />
          <ArrowRightOnRectangleIcon v-else class="size-6" />
        </div>
        
        <h2 class="modal-title">{{ isLoggingOut ? 'Logging Out...' : 'Log Out' }}</h2>
        <p class="modal-text">
          {{ isLoggingOut ? 'Saving your session and signing you out securely.' : 'Are you sure you want to log out of your account?' }}
        </p>
        
        <div class="user-info" v-if="(user?.email || user?.username) && !isLoggingOut">
          <span class="email-text">{{ user?.email || user?.username }}</span>
        </div>

        <!-- Progress bar for visual polish -->
        <div v-if="isLoggingOut" class="logout-progress-container">
          <div class="logout-progress-bar"></div>
        </div>
      </div>

      <div class="modal-footer" v-if="!isLoggingOut">
        <button @click="handleConfirm" class="btn-confirm">
          <ArrowRightOnRectangleIcon class="size-4 mr-0.5" />
          Log Out
        </button>
        <button @click="emit('close')" class="btn-cancel">
          Cancel
        </button>
      </div>
    </div>
  </div>
</template>

<style scoped>
.modal-overlay {
  position: fixed;
  inset: 0;
  background-color: rgba(2, 6, 23, 0.75);
  backdrop-filter: blur(4px);
  display: flex;
  align-items: center;
  justify-content: center;
  z-index: 9999;
}

.simple-modal-container {
  background-color: rgba(15, 23, 42, 0.4); /* Slate 900 with more transparency */
  backdrop-filter: blur(24px);
  width: 90%;
  max-width: 360px;
  border-radius: 20px;
  border: 1px solid rgba(255, 255, 255, 0.1);
  box-shadow: 0 25px 40px -5px rgba(0, 0, 0, 0.5);
  animation: simpleFade 0.2s ease-out;
  overflow: hidden;
  transition: transform 0.3s ease;
}

.modal-shaking {
  animation: modalPulse 1.5s ease-in-out infinite;
}

@keyframes modalPulse {
  0% { transform: scale(1); }
  50% { transform: scale(1.02); }
  100% { transform: scale(1); }
}

@keyframes simpleFade {
  from { opacity: 0; transform: scale(0.95); }
  to { opacity: 1; transform: scale(1); }
}

.modal-header {
  display: flex;
  justify-content: flex-end;
  padding: 12px 12px 0;
}

.close-btn {
  color: #64748b;
  border: none;
  background: none;
  cursor: pointer;
  padding: 4px;
  border-radius: 6px;
  transition: all 0.2s;
}

.close-btn:hover {
  color: #94a3b8;
  background-color: rgba(255, 255, 255, 0.05);
}

.modal-body {
  padding: 0 24px 24px;
  text-align: center;
  display: flex;
  flex-direction: column;
  align-items: center;
}

.icon-circle {
  width: 48px;
  height: 48px;
  background-color: rgba(79, 70, 229, 0.1);
  color: #818cf8;
  border-radius: 50%;
  display: flex;
  align-items: center;
  justify-content: center;
  margin-bottom: 16px;
  transition: all 0.5s ease;
}

.modal-title {
  color: #f8fafc;
  font-size: 1.25rem;
  font-weight: 600;
  margin: 0 0 8px 0;
  transition: all 0.3s ease;
}

.modal-text {
  color: #94a3b8;
  font-size: 0.875rem;
  line-height: 1.5;
  margin: 0 0 16px 0;
}

.user-info {
  background-color: rgba(255, 255, 255, 0.03);
  padding: 6px 14px;
  border-radius: 100px;
  border: 1px solid rgba(255, 255, 255, 0.05);
}

.email-text {
  color: #cbd5e1;
  font-size: 0.8125rem;
  font-weight: 500;
}

.logout-progress-container {
  width: 100%;
  height: 4px;
  background-color: rgba(255, 255, 255, 0.05);
  border-radius: 2px;
  margin-top: 12px;
  overflow: hidden;
}

.logout-progress-bar {
  height: 100%;
  background: linear-gradient(90deg, #6366f1, #818cf8);
  width: 0%;
  animation: progressFill 1.5s linear forwards;
}

@keyframes progressFill {
  0% { width: 0%; }
  100% { width: 100%; }
}

.modal-footer {
  padding: 0 24px 24px;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.btn-confirm {
  width: 100%;
  padding: 10px;
  background-color: #1e293b; /* Slate 800 */
  color: #cbd5e1; /* Slate 300 */
  border: 1px solid #334155; /* Slate 700 */
  border-radius: 10px;
  font-size: 0.875rem;
  font-weight: 600;
  cursor: pointer;
  transition: all 0.2s;
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
}

.btn-confirm:hover {
  background-color: #334155; /* Slate 700 */
  color: #f8fafc; /* Slate 50 */
  border-color: #475569; /* Slate 600 */
}

.btn-cancel {
  width: 100%;
  padding: 10px;
  background-color: transparent;
  color: #64748b;
  border: none;
  font-size: 0.875rem;
  font-weight: 600;
  cursor: pointer;
  transition: all 0.2s;
}

.btn-cancel:hover {
  color: #94a3b8;
  background-color: rgba(255, 255, 255, 0.03);
}
</style>
