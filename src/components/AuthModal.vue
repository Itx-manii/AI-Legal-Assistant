<script setup lang="ts">
import { ref } from 'vue'
import { XMarkIcon } from '@heroicons/vue/24/outline'
import AuthService from '../services/auth.service'
import { GoogleLogin } from 'vue3-google-login'

const props = defineProps<{
    initialTab?: 'login' | 'signup'
}>()

const emit = defineEmits(['login', 'close'])

const activeTab = ref<'login' | 'signup'>(props.initialTab || 'login')

const username = ref('')
const email = ref('')
const password = ref('')
const loading = ref(false)
const errorMessage = ref('')
const successMessage = ref('')

const handleSubmit = async () => {
    loading.value = true;
    errorMessage.value = '';
    successMessage.value = '';
    try {
        if (activeTab.value === 'login') {
            await AuthService.login({ username: username.value, password: password.value });
            emit('login');
        } else {
            await AuthService.register({ username: username.value, email: email.value, password: password.value });
            activeTab.value = 'login';
            successMessage.value = 'Registration successful! Please login.';
            password.value = '';
        }
    } catch (error: any) {
        errorMessage.value = error.message;
    } finally {
        loading.value = false;
    }
}

const handleGoogleCallback = (response: any) => {
    loading.value = true;
    errorMessage.value = '';
    successMessage.value = '';
    
    // The response includes 'credential' which is the ID Token
    if (response.credential) {
        AuthService.googleLogin(response.credential).then(() => {
             emit('login');
        }).catch(err => {
            errorMessage.value = err.message || "Backend login failed";
        }).finally(() => {
            loading.value = false;
        });
    } else {
        errorMessage.value = "Identity verification failed";
        loading.value = false;
    }
}
</script>

<template>
  <div class="auth-modal-overlay">
    <!-- Overlay -->
    <div @click="emit('close')" class="auth-modal-backdrop"></div>

    <!-- Modal -->
    <div class="auth-modal-card">
        <!-- Close Button -->
        <button 
            @click="emit('close')"
            class="auth-modal-close"
        >
            <XMarkIcon class="size-6" />
        </button>

        <!-- Tabs -->
        <div class="auth-tabs">
            <button 
                @click="activeTab = 'login'"
                class="auth-tab-btn"
                :class="activeTab === 'login' ? 'auth-tab-active' : 'auth-tab-inactive'"
            >
                Login
                <div v-if="activeTab === 'login'" class="auth-tab-indicator"></div>
            </button>
            <button 
                @click="activeTab = 'signup'"
                class="auth-tab-btn"
                :class="activeTab === 'signup' ? 'auth-tab-active' : 'auth-tab-inactive'"
            >
                Sign Up
                <div v-if="activeTab === 'signup'" class="auth-tab-indicator"></div>
            </button>
        </div>

        <div class="auth-content">
            <div class="auth-header">
                <h2 class="auth-title">
                    {{ activeTab === 'login' ? 'Welcome Back' : 'Create Account' }}
                </h2>
                <p class="auth-subtitle">
                    {{ activeTab === 'login' ? 'Login to unlock Lawyer Mode features' : 'Sign up to access professional legal analysis' }}
                </p>
            </div>

            <!-- Google Login Component -->
            <div class="flex justify-center mb-6 w-full google-btn-container">
                <GoogleLogin 
                    :callback="handleGoogleCallback" 
                    :button-config="{
                        theme: 'filled_black',
                        size: 'large',
                        shape: 'pill',
                        text: 'continue_with'
                    }"
                />
            </div>


            <div class="auth-divider">
                <div class="auth-divider-line">
                    <div class="w-full border-t border-slate-800"></div>
                </div>
                <div class="auth-divider-text">
                    <span>Or continue with email</span>
                </div>
            </div>

            <form @submit.prevent="handleSubmit" class="auth-form-group">
                <div>
                    <label for="username" class="auth-label">Username</label>
                    <input 
                        id="username"
                        name="username"
                        v-model="username"
                        type="text" 
                        class="auth-input"
                        placeholder="username"
                        required
                    >
                </div>
                <div v-if="activeTab === 'signup'">
                    <label for="email" class="auth-label">Email</label>
                    <input 
                        id="email"
                        name="email"
                        v-model="email"
                        type="email" 
                        class="auth-input"
                        placeholder="you@example.com"
                        required
                    >
                </div>
                <div>
                    <label for="password" class="auth-label">Password</label>
                    <input 
                        id="password"
                        name="password"
                        v-model="password"
                        type="password" 
                        class="auth-input"
                        placeholder="••••••••"
                        required
                    >
                </div>
                
                <div v-if="errorMessage" class="text-red-500 text-sm mt-2 text-center">
                    {{ errorMessage }}
                </div>
                <div v-if="successMessage" class="text-emerald-500 text-sm mt-2 text-center">
                    {{ successMessage }}
                </div>

                <button 
                    type="submit"
                    class="btn-submit-auth"
                    :disabled="loading"
                >
                    {{ loading ? 'Processing...' : (activeTab === 'login' ? 'Login' : 'Create Account') }}
                </button>
            </form>

        </div>
    </div>
  </div>
</template>

<style scoped>
.google-btn-container :deep(*) {
    outline: none !important;
    box-shadow: none !important;
    border-color: transparent !important;
}

.google-btn-container :deep(iframe) {
    border: none !important;
}
</style>
