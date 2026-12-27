<script setup lang="ts">
import { useI18n } from 'vue-i18n'
import type { TorrentDetails } from '@/api/types'
import { useFormatters } from '@/utils/format'

defineProps<{ id: string | null, details?: TorrentDetails | null }>()
const { t } = useI18n()
const { formatBytes } = useFormatters()
</script>

<template>
  <a-popover v-if="id && id !== 'null'" :trigger="['hover', 'focus']">
    <span tabindex="0" class="table-cell-ellipsis torrent-id">{{ id }}</span>
    <template #content>
      <dl class="torrent-details">
        <dt class="muted">{{ t('banHistory.torrentId') }}</dt>
        <dd>{{ id }}</dd>
        <dt class="muted">{{ t('torrentDetails.identifier') }}</dt>
        <dd>{{ details?.identifier || t('common.notAvailable') }}</dd>
        <dt class="muted">{{ t('torrentDetails.size') }}</dt>
        <dd>{{ details?.size == null ? t('common.notAvailable') : formatBytes(details.size) }}</dd>
        <template v-if="details?.tags">
          <dt class="muted">{{ t('torrentDetails.tags') }}</dt>
          <dd class="torrent-tags">
            <a-tag v-for="tag in details.tags" :key="tag" color="green">{{ tag }}</a-tag>
            <span v-if="!details.tags.length">{{ t('common.notAvailable') }}</span>
          </dd>
        </template>
      </dl>
    </template>
  </a-popover>
  <span v-else>{{ t('common.notAvailable') }}</span>
</template>

<style scoped>
.torrent-id {
  cursor: help;
}
.torrent-details {
  display: grid;
  grid-template-columns: auto minmax(0, 1fr);
  gap: 6px 12px;
  margin: 0;
  width: min(400px, 75vw);
  line-height: 1.5;
}
dd {
  margin: 0;
  overflow-wrap: anywhere;
}
.torrent-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
  max-height: 10rem;
  overflow-y: auto;
}
.torrent-tags :deep(.arco-tag) {
  max-width: 100%;
  white-space: normal;
  height: auto;
}
@media (max-width: 540px) {
  .torrent-details {
    grid-template-columns: 1fr;
    gap: 2px;
  }
  dd + dt {
    margin-top: 6px;
  }
}
</style>
