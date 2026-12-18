<script setup lang="ts">
import { computed, ref, watchEffect } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { IconRefresh } from '@arco-design/web-vue/es/icon'
import PageHeader from '@/components/PageHeader.vue'
import AnalyseModuleCards from '@/components/admin/AnalyseModuleCards.vue'
import {
  pointsModuleIds,
  reportingRiskModuleIdSet,
  reportingRiskModuleIds,
  taskManagedModuleIds,
} from '@/router/adminModuleScopes'

const { t } = useI18n()
const route = useRoute()
const router = useRouter()
const cardsRef = ref<InstanceType<typeof AnalyseModuleCards> | null>(null)

const isPointsScope = computed(() => route.name === 'admin-points-modules')
const filterModuleId = computed(() =>
  typeof route.query.module === 'string' && route.query.module ? route.query.module : undefined,
)
const excludedModuleIds = computed(() =>
  isPointsScope.value
    ? undefined
    : [...pointsModuleIds, ...taskManagedModuleIds, ...reportingRiskModuleIds],
)

watchEffect(() => {
  if (!isPointsScope.value && filterModuleId.value && reportingRiskModuleIdSet.has(filterModuleId.value)) {
    void router.replace('/admin/btn/reporting-risk')
  }
})

function refresh() {
  void cardsRef.value?.load()
}
</script>

<template>
  <div class="page-stack modules-page">
    <PageHeader
      :title="t(isPointsScope ? 'admin.pointsModules.title' : 'admin.modules.title')"
      :description="t(
        isPointsScope ? 'admin.pointsModules.description' : 'admin.modules.description',
      )"
    >
      <template #actions>
        <a-button :loading="cardsRef?.loading" @click="refresh">
          <template #icon><IconRefresh /></template>
          {{ t('admin.common.refresh') }}
        </a-button>
      </template>
    </PageHeader>

    <a-alert type="info" show-icon>
      <template #title>
        {{ t('admin.modules.hotReloadTitle') }}
      </template>
      {{ t('admin.modules.hotReloadText') }}
    </a-alert>

    <a-alert v-if="filterModuleId" type="info">
      {{ t('admin.organization.moduleSettings') }}
      <template #action>
        <router-link :to="route.path">{{ t('admin.tasks.filters.all') }}</router-link>
      </template>
    </a-alert>

    <AnalyseModuleCards
      ref="cardsRef"
      :include-ids="isPointsScope ? pointsModuleIds : undefined"
      :exclude-ids="excludedModuleIds"
      :filter-module-id="filterModuleId"
    />
  </div>
</template>

<style scoped>
.modules-page {
  width: 100%;
}
</style>
