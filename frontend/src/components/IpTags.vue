<script setup lang="ts">
import { useI18n } from 'vue-i18n'
import type { IpTag } from '@/api/types'
import IpTagIcon from '@/components/IpTagIcon.vue'

defineProps<{ tags?: IpTag[] }>()
const { t } = useI18n()
</script>

<template>
  <div v-if="tags?.length" class="ip-tags">
    <a-tag v-for="tag in tags.length > 2 ? tags.slice(0, 1) : tags" :key="tag.name" :color="tag.color">
      <template v-if="tag.icon" #icon><IpTagIcon :name="tag.icon" /></template>
      {{ tag.name }}
    </a-tag>
    <a-popover v-if="tags.length > 2" :trigger="['hover', 'focus']">
      <a-tag tabindex="0" :aria-label="t('ipTags.all')">...</a-tag>
      <template #content>
        <div class="ip-tags expanded">
          <a-tag v-for="tag in tags" :key="tag.name" :color="tag.color">
            <template v-if="tag.icon" #icon><IpTagIcon :name="tag.icon" /></template>
            {{ tag.name }}
          </a-tag>
        </div>
      </template>
    </a-popover>
  </div>
</template>

<style scoped>
.ip-tags { display: flex; flex-wrap: wrap; gap: 4px; }
.ip-tags :deep(.arco-tag) { height: auto; max-width: 100%; white-space: normal; overflow-wrap: anywhere; }
.expanded { max-width: min(75vw, 380px); max-height: 45vh; overflow: auto; }
</style>
