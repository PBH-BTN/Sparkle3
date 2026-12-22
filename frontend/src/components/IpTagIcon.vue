<script lang="ts">
import type { Component } from 'vue'
import * as ArcoIcons from '@arco-design/web-vue/es/icon'

const COMMON_IP_TAG_ICON_NAMES = [
  'icon-tag',
  'icon-safe',
  'icon-bug',
  'icon-cloud',
  'icon-fire',
  'icon-star',
  'icon-heart',
  'icon-location',
  'icon-public',
  'icon-wifi',
  'icon-robot',
  'icon-user',
  'icon-lock',
  'icon-exclamation-circle',
  'icon-info-circle',
  'icon-check-circle',
  'icon-close-circle',
  'icon-thunderbolt',
  'icon-trophy',
  'icon-bookmark',
  'icon-folder',
  'icon-apps',
  'icon-storage',
  'icon-desktop',
  'icon-mobile',
  'icon-code',
  'icon-link',
  'icon-eye',
]

export function normalizeIpTagIconName(raw?: string | null): string {
  if (!raw) return ''
  const trimmed = raw.trim()
  if (!trimmed) return ''
  const kebab = trimmed
    .replace(/^Icon(?=[0-9])/, 'icon-')
    .replace(/([a-z0-9])([A-Z])/g, '$1-$2')
    .replace(/([A-Z]+)([A-Z][a-z])/g, '$1-$2')
    .replace(/_/g, '-')
    .toLowerCase()
  return kebab.startsWith('icon-') ? kebab : `icon-${kebab}`
}

const allIcons: Record<string, Component> = {}
for (const [exportName, component] of Object.entries(ArcoIcons)) {
  if (!exportName.startsWith('Icon')) continue
  if (component && (typeof component === 'object' || typeof component === 'function')) {
    allIcons[normalizeIpTagIconName(exportName)] = component as Component
  }
}

export const IP_TAG_ICONS: Record<string, Component> = allIcons

const commonSet = new Set(COMMON_IP_TAG_ICON_NAMES)
export const IP_TAG_ICON_NAMES: string[] = [
  ...COMMON_IP_TAG_ICON_NAMES.filter(name => name in allIcons),
  ...Object.keys(allIcons)
    .filter(name => !commonSet.has(name))
    .sort(),
]

export function resolveIpTagIcon(name?: string | null): Component | undefined {
  if (!name) return undefined
  return IP_TAG_ICONS[name] ?? IP_TAG_ICONS[normalizeIpTagIconName(name)]
}

export function hasIpTagIcon(name?: string | null): boolean {
  return Boolean(resolveIpTagIcon(name))
}
</script>

<script setup lang="ts">
import { computed } from 'vue'

const props = defineProps<{ name?: string | null }>()
const iconComponent = computed(() => resolveIpTagIcon(props.name))
</script>

<template>
  <component :is="iconComponent" v-if="iconComponent" />
</template>
