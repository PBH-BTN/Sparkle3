<script setup lang="ts">
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import type { IpTag } from '@/api/types'
import IpTagIcon from '@/components/IpTagIcon.vue'

const props = defineProps<{ tags?: IpTag[] }>()
const { t } = useI18n()

const orderedTags = computed(() => {
  const list = props.tags
  if (!list?.length) return []
  return [...list].sort((a, b) => Number(!!a.partial) - Number(!!b.partial))
})
</script>

<template>
  <div v-if="orderedTags.length" class="ip-tags">
    <a-tag
      v-for="tag in orderedTags.length > 2 ? orderedTags.slice(0, 1) : orderedTags"
      :key="`${tag.name}:${tag.partial ? 'p' : 'f'}`"
      :color="tag.color"
      :class="{ 'ip-tag-partial': tag.partial }"
    >
      <template v-if="tag.icon" #icon><IpTagIcon :name="tag.icon" /></template>
      {{ tag.name }}
    </a-tag>
    <a-popover v-if="orderedTags.length > 2" :trigger="['hover', 'focus']">
      <a-tag tabindex="0" :aria-label="t('ipTags.all')">...</a-tag>
      <template #content>
        <div class="ip-tags expanded">
          <a-tag
            v-for="tag in orderedTags"
            :key="`${tag.name}:${tag.partial ? 'p' : 'f'}`"
            :color="tag.color"
            :class="{ 'ip-tag-partial': tag.partial }"
          >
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
.ip-tags :deep(.arco-tag.ip-tag-partial) {
  border: 1px dashed rgba(255, 255, 255, 0.78) !important;
  opacity: 0.72;
  filter: brightness(0.85);
}
.expanded { max-width: min(75vw, 380px); max-height: 45vh; overflow: auto; }
</style>
