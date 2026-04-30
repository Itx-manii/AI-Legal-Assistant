<script setup lang="ts">
import { AcademicCapIcon, UserIcon } from '@heroicons/vue/24/outline'

const props = defineProps<{
    modelValue: 'simple' | 'lawyer'
}>()

const emit = defineEmits(['request-mode'])
</script>

<template>
  <div class="mode-toggle-component">
    <!-- Active Background Slider -->
    <div 
        class="mode-toggle-slider"
        :class="modelValue === 'simple' ? 'translate-x-0' : 'translate-x-full'"
    ></div>

    <button
        @click="emit('request-mode', 'simple')"
        class="mode-toggle-option"
        :class="modelValue === 'simple' ? 'mode-toggle-text-active' : 'mode-toggle-text-inactive'"
    >
        <UserIcon class="size-4" />
        Simple
    </button>

    <button
        @click="emit('request-mode', 'lawyer')"
        class="mode-toggle-option"
        :class="modelValue === 'lawyer' ? 'mode-toggle-text-active' : 'mode-toggle-text-inactive'"
    >
        <AcademicCapIcon class="size-4" />
        Lawyer
    </button>
  </div>
</template>
