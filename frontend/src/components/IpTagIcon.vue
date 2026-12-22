<script lang="ts">
import type { Component } from 'vue'
import {
  IconApps,
  IconBookmark,
  IconBug,
  IconCheckCircle,
  IconCloseCircle,
  IconCloud,
  IconCode,
  IconDesktop,
  IconExclamationCircle,
  IconEye,
  IconFire,
  IconFolder,
  IconHeart,
  IconInfoCircle,
  IconLink,
  IconLocation,
  IconLock,
  IconMobile,
  IconPublic,
  IconRobot,
  IconSafe,
  IconStar,
  IconStorage,
  IconTag,
  IconThunderbolt,
  IconTrophy,
  IconUser,
  IconWifi,
} from '@arco-design/web-vue/es/icon'

export const IP_TAG_ICONS: Record<string, Component> = {
  'icon-tag': IconTag,
  'icon-safe': IconSafe,
  'icon-bug': IconBug,
  'icon-cloud': IconCloud,
  'icon-fire': IconFire,
  'icon-star': IconStar,
  'icon-heart': IconHeart,
  'icon-location': IconLocation,
  'icon-public': IconPublic,
  'icon-wifi': IconWifi,
  'icon-robot': IconRobot,
  'icon-user': IconUser,
  'icon-lock': IconLock,
  'icon-exclamation-circle': IconExclamationCircle,
  'icon-info-circle': IconInfoCircle,
  'icon-check-circle': IconCheckCircle,
  'icon-close-circle': IconCloseCircle,
  'icon-thunderbolt': IconThunderbolt,
  'icon-trophy': IconTrophy,
  'icon-bookmark': IconBookmark,
  'icon-folder': IconFolder,
  'icon-apps': IconApps,
  'icon-storage': IconStorage,
  'icon-desktop': IconDesktop,
  'icon-mobile': IconMobile,
  'icon-code': IconCode,
  'icon-link': IconLink,
  'icon-eye': IconEye,
}

export const IP_TAG_ICON_NAMES = Object.keys(IP_TAG_ICONS)
</script>

<script setup lang="ts">
import { computed } from 'vue'

const props = defineProps<{ name?: string | null }>()
const iconComponent = computed(() => (props.name ? IP_TAG_ICONS[props.name] : undefined))
</script>

<template>
  <component :is="iconComponent" v-if="iconComponent" />
</template>
