<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { Message } from '@arco-design/web-vue'
import { adminApi } from '@/api/admin'
import { ApiError } from '@/api/http'
import type { ClientFeature, ClientFeatures } from '@/api/adminTypes'
import PageHeader from '@/components/PageHeader.vue'

type Feature = Pick<ClientFeature, 'mode' | 'feature'>
type FeatureGroup = { matchAll: boolean; entries: Feature[] }
type Client = Pick<ClientFeature, 'client' | 'requiredPeer' | 'requiredName' | 'priority'> & { sets: FeatureGroup[] }

const { t } = useI18n()
const modes = ['PREFIX', 'NAME', 'AZ', 'SHADOW', 'MAINLINE', 'SIMPLE', 'SPECIAL']
const formats = ['BitSpirit', 'BitLord', 'BitComet', 'Shareaza', 'I2PSnark', 'Experimental', 'Mainline']
const snapshot = ref<ClientFeatures>({ revision: 0, rules: [] })
const search = ref('')
const busy = ref(false)
const failed = ref(false)
const visible = ref(false)
const original = ref('')
const draft = ref<Client>(empty())

function newGroup(): FeatureGroup {
  return { matchAll: false, entries: [{ mode: 'PREFIX', feature: '' }] }
}

function empty(): Client {
  return { client: '', requiredPeer: '', requiredName: '', priority: 0, sets: [newGroup()] }
}

const groups = computed(() => {
  const map = new Map<string, Client>()
  const sets = new Map<string, FeatureGroup>()
  for (const { mode, feature, group, matchAll, ...fields } of snapshot.value.rules) {
    const client = map.get(fields.client) ?? { ...fields, sets: [] as FeatureGroup[] }
    const key = group + ':' + fields.client
    let set = sets.get(key)
    if (!set) {
      set = { matchAll, entries: [] }
      sets.set(key, set)
      client.sets.push(set)
    }
    set.entries.push({ mode, feature })
    map.set(fields.client, client)
  }
  const term = search.value.trim().toLowerCase()
  return [...map.values()].filter(g =>
    [g.client, g.requiredPeer, g.requiredName, ...g.sets.flatMap(set => set.entries.map(r => r.feature))]
      .some(value => value.toLowerCase().includes(term)))
    .sort((a, b) => b.priority - a.priority || a.client.localeCompare(b.client))
})

async function load() {
  busy.value = true
  failed.value = false
  try {
    snapshot.value = await adminApi.clientFeatures()
  } catch {
    failed.value = true
  } finally {
    busy.value = false
  }
}

function edit(group?: Client) {
  original.value = group?.client ?? ''
  draft.value = group ? {
    ...group,
    sets: group.sets.map(set => ({ ...set, entries: set.entries.map(entry => ({ ...entry })) })),
  } : empty()
  visible.value = true
}

async function replace(previous: string, additions: ClientFeature[]) {
  if (busy.value) return
  busy.value = true
  try {
    const { revision, rules } = snapshot.value
    const next = rules.filter(r => r.client !== previous)
    const index = rules.findIndex(r => r.client === previous)
    next.splice(index < 0 ? next.length : index, 0, ...additions)
    snapshot.value = await adminApi.saveClientFeatures({ revision, rules: next })
    visible.value = false
  } catch (error) {
    const status = error instanceof ApiError ? error.status : 0
    Message.error(t(status === 409 ? 'clientFeatures.conflict' : status === 400 ? 'clientFeatures.invalid' : 'common.requestFailed'))
  } finally {
    busy.value = false
  }
}

function save() {
  const { sets, client, requiredPeer, requiredName } = draft.value
  const priority = Number(draft.value.priority ?? 0)
  const additions = sets.flatMap(({ entries, matchAll }, group) => entries.map(({ mode, feature }) => ({
    group, matchAll, priority,
    mode, feature: feature.trim(), client: client.trim(),
    requiredPeer: requiredPeer.trim(), requiredName: requiredName.trim(),
  })))
  if (!client.trim() || !Number.isInteger(priority) || priority < -9999 || priority > 9999 || additions.some(r => !r.feature ||
    (r.mode === 'AZ' && !/^[A-Za-z0-9]{2,3}$/.test(r.feature)) ||
    (['SHADOW', 'MAINLINE'].includes(r.mode) && !/^[A-Za-z]$/.test(r.feature)))) {
    Message.error(t('clientFeatures.invalid'))
    return
  }
  const others = snapshot.value.rules.filter(r => r.client !== original.value)
  const keys = [...others, ...additions].map(r => JSON.stringify([
    r.matchAll ? [r.client, r.group] : null, r.mode, r.mode === 'NAME' ? r.feature.toLowerCase() : r.feature,
  ]))
  if (others.some(r => r.client === client.trim()) || new Set(keys).size !== keys.length) {
    Message.error(t('clientFeatures.duplicate'))
    return
  }
  return replace(original.value, additions)
}

onMounted(load)
</script>

<template>
  <div class="page-stack">
    <PageHeader :title="t('admin.organization.pages.client-features')">
      <template #actions>
        <a-button type="primary" :disabled="busy || failed" @click="edit()">{{ t('clientFeatures.create') }}</a-button>
      </template>
    </PageHeader>
    <a-card class="surface-card table-card">
      <a-space direction="vertical" fill size="medium">
        <a-alert>{{ t('clientFeatures.hint') }} {{ t('clientFeatures.history') }}</a-alert>
        <a-input-search v-model="search" allow-clear :placeholder="t('clientFeatures.search')" />
        <a-button v-if="failed" @click="load">{{ t('common.retry') }}</a-button>
        <a-table v-else :data="groups" row-key="client" :loading="busy" :scroll="{ x: 800 }" :pagination="{ pageSize: 20 }">
          <template #columns>
            <a-table-column data-index="client" :title="t('clientDiscovery.clientType')" />
            <a-table-column data-index="priority" :title="t('clientFeatures.priorityColumn')" :width="100" />
            <a-table-column :title="t('clientFeatures.identify')">
              <template #cell="{ record }">
                <div v-for="(set, index) in record.sets" :key="index" class="summary">
                  <a-tag :color="set.matchAll ? 'purple' : 'arcoblue'">
                    {{ t(set.matchAll ? 'clientFeatures.all' : 'clientFeatures.any') }}
                  </a-tag>
                  <div v-for="item in set.entries" :key="item.mode + ':' + item.feature">
                    {{ t('clientFeatures.modes.' + item.mode) }} <code>{{ item.feature }}</code>
                  </div>
                </div>
              </template>
            </a-table-column>
            <a-table-column :title="t('clientFeatures.required')">
              <template #cell="{ record }">
                <div v-if="record.requiredPeer">{{ t('clientFeatures.prefix') }} <code>{{ record.requiredPeer }}</code></div>
                <div v-if="record.requiredName">{{ t('clientFeatures.name') }} <code>{{ record.requiredName }}</code></div>
                <span v-if="!record.requiredPeer && !record.requiredName" class="muted">—</span>
              </template>
            </a-table-column>
            <a-table-column :width="180" align="right" fixed="right">
              <template #cell="{ record }">
                <a-button type="text" @click="edit(record)">{{ t('common.edit') }}</a-button>
                <a-popconfirm :content="t('clientFeatures.confirm', { client: record.client })" @ok="replace(record.client, [])">
                  <a-button type="text" status="danger">{{ t('common.delete') }}</a-button>
                </a-popconfirm>
              </template>
            </a-table-column>
          </template>
        </a-table>
      </a-space>
    </a-card>
    <a-modal v-model:visible="visible" :width="'min(640px, 96vw)'" :title="original || t('clientFeatures.create')"
      :ok-text="t('common.save')" :ok-loading="busy" :on-before-ok="async () => { await save(); return false }">
      <a-form :model="draft" layout="vertical">
        <a-form-item :label="t('clientDiscovery.clientType')" required>
          <a-input v-model="draft.client" :max-length="100" />
        </a-form-item>
        <a-form-item :label="t('clientFeatures.priorityColumn')" :extra="t('clientFeatures.priorityHint')">
          <a-input-number v-model="draft.priority" :min="-9999" :max="9999" :precision="0" />
        </a-form-item>
        <strong>{{ t('clientFeatures.identify') }}</strong>
        <p class="muted">{{ t('clientFeatures.priority') }}</p>
        <section v-for="(set, group) in draft.sets" :key="group" class="set">
          <div class="set-head">
            <a-radio-group v-model="set.matchAll" type="button">
              <a-radio :value="false">{{ t('clientFeatures.any') }}</a-radio>
              <a-radio :value="true">{{ t('clientFeatures.all') }}</a-radio>
            </a-radio-group>
            <a-button v-if="draft.sets.length > 1" type="text" status="danger" @click="draft.sets.splice(group, 1)">
              {{ t('clientFeatures.removeGroup') }}
            </a-button>
          </div>
          <p class="muted">{{ t(set.matchAll ? 'clientFeatures.allHint' : 'clientFeatures.anyHint') }}</p>
          <div v-for="(entry, index) in set.entries" :key="index" class="feature">
            <a-select v-model="entry.mode" @change="entry.feature = ''">
              <a-option v-for="mode in modes" :key="mode" :value="mode">{{ t('clientFeatures.modes.' + mode) }}</a-option>
            </a-select>
            <a-select v-if="entry.mode === 'SPECIAL'" v-model="entry.feature" :options="formats" />
            <a-input v-else v-model="entry.feature" :max-length="entry.mode === 'NAME' ? 100 : 20" />
            <a-button :disabled="set.entries.length === 1" status="danger" @click="set.entries.splice(index, 1)">
              {{ t('common.delete') }}
            </a-button>
          </div>
          <a-button long @click="set.entries.push({ mode: 'PREFIX', feature: '' })">{{ t('clientFeatures.add') }}</a-button>
        </section>
        <a-button long type="outline" @click="draft.sets.push(newGroup())">{{ t('clientFeatures.addGroup') }}</a-button>
        <a-divider />
        <strong>{{ t('clientFeatures.required') }}</strong>
        <p class="muted">{{ t('clientFeatures.hint') }}</p>
        <a-form-item :label="t('clientFeatures.prefix')"><a-input v-model="draft.requiredPeer" :max-length="20" /></a-form-item>
        <a-form-item :label="t('clientFeatures.name')"><a-input v-model="draft.requiredName" :max-length="100" /></a-form-item>
      </a-form>
    </a-modal>
  </div>
</template>

<style scoped>
.set { padding: 12px; border: 1px solid var(--color-border-2); border-radius: 6px; margin-bottom: 12px; }
.set-head { display: flex; justify-content: space-between; flex-wrap: wrap; gap: 8px; }
.summary + .summary { margin-top: 8px; }
.feature { display: grid; grid-template-columns: 2fr 3fr auto; gap: 8px; margin-bottom: 8px; }
.table-card :deep(td) { overflow-wrap: anywhere; }
@media (max-width: 720px) {
  .feature { grid-template-columns: 1fr auto; }
  .feature > :first-child { grid-column: 1 / -1; }
}
</style>
