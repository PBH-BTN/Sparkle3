<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { Message } from '@arco-design/web-vue'
import { adminApi } from '@/api/admin'
import type { BtClassifier } from '@/api/adminTypes'

const { t } = useI18n()
const DISCARDED_TAG = '*DISCARDED*'
const form = ref<BtClassifier>({ enabled: false, tags: [], rules: [] })
const assignableTags = computed(() => [
  DISCARDED_TAG,
  ...form.value.tags.filter(tag => tag !== DISCARDED_TAG),
])
const fields = ['any', 'all', 'exclude', 'extensions'] as const
const loaded = ref(false)
const busy = ref(false)
const sample = ref('')
const size = ref(0)
const torrentId = ref('')
const preview = ref<string[]>()
const stored = ref<string[]>()

async function load() {
  busy.value = true
  try {
    form.value = await adminApi.btClassifier()
    loaded.value = true
  } catch {
    loaded.value = false
  } finally {
    busy.value = false
  }
}

function changeTags(values: unknown) {
  if (!Array.isArray(values) || values.some(value => typeof value !== 'string')) return
  if (form.value.rules.some(rule => rule.tags.some(tag => tag !== DISCARDED_TAG && !values.includes(tag)))) {
    Message.warning(t('btClassifier.used'))
    return
  }
  form.value.tags = values
}

function add() {
  form.value.rules.push({
    enabled: true, tags: [], any: [], all: [], exclude: [], extensions: [], stop: false,
  })
}

function move(index: number, delta: number) {
  const rules = form.value.rules
  const [rule] = rules.splice(index, 1)
  rules.splice(index + delta, 0, rule)
}

async function run(action: 'save' | 'preview' | 'lookup') {
  busy.value = true
  try {
    if (action === 'save') {
      form.value = await adminApi.saveBtClassifier(form.value)
      Message.success(t('btClassifier.saved'))
    } else if (action === 'preview') {
      preview.value = await adminApi.previewBtClassifier(form.value, sample.value, size.value)
    } else {
      stored.value = await adminApi.btClassifierTags(torrentId.value)
    }
  } catch {
    Message.error(t(action === 'lookup' ? 'common.requestFailed' : 'btClassifier.invalid'))
  } finally {
    busy.value = false
  }
}

watch([form, sample, size], () => { preview.value = undefined }, { deep: true })
watch(torrentId, () => { stored.value = undefined })
onMounted(load)
</script>

<template>
  <a-card class="surface-card classifier" :title="t('btClassifier.title')">
    <a-spin :loading="busy" style="width: 100%">
      <a-form v-if="loaded" :model="form" layout="vertical" :disabled="busy">
        <a-space>
          <a-switch v-model="form.enabled" />
          {{ t('btClassifier.enabled') }}
        </a-space>
        <p>{{ t('btClassifier.help') }}</p>
        <a-form-item :label="t('btClassifier.tags')">
          <a-select :model-value="form.tags" multiple allow-create allow-search :limit="64"
            :placeholder="t('btClassifier.enter')" @change="changeTags" />
        </a-form-item>
        <p>{{ t('btClassifier.conditions') }}</p>
        <p v-if="!form.rules.length">{{ t('btClassifier.noRules') }}</p>
        <section v-for="(rule, index) in form.rules" :key="index" class="rule">
          <a-space wrap class="controls">
            <strong>{{ t('btClassifier.rule', { n: index + 1 }) }}</strong>
            <a-checkbox v-model="rule.enabled">{{ t('btClassifier.active') }}</a-checkbox>
            <a-checkbox v-model="rule.stop">{{ t('btClassifier.stop') }}</a-checkbox>
            <a-button size="small" :disabled="!index" @click="move(index, -1)">{{ t('btClassifier.up') }}</a-button>
            <a-button size="small" :disabled="index === form.rules.length - 1" @click="move(index, 1)">{{ t('btClassifier.down') }}</a-button>
            <a-button size="small" status="danger" @click="form.rules.splice(index, 1)">{{ t('btClassifier.remove') }}</a-button>
          </a-space>
          <div class="conditions">
            <a-form-item v-for="field in fields" :key="field" :label="t('btClassifier.' + field)">
              <a-select v-model="rule[field]" multiple allow-create allow-search :limit="32" :placeholder="t('btClassifier.enter')" />
            </a-form-item>
            <a-form-item :label="t('btClassifier.min')">
              <a-input-number :model-value="rule.minMiB ?? undefined" @update:model-value="rule.minMiB = $event" allow-clear :precision="0" :min="0" />
            </a-form-item>
            <a-form-item :label="t('btClassifier.max')">
              <a-input-number :model-value="rule.maxMiB ?? undefined" @update:model-value="rule.maxMiB = $event" allow-clear :precision="0" :min="1" />
            </a-form-item>
          </div>
          <a-form-item :label="t('btClassifier.assign')">
            <a-select v-model="rule.tags" multiple :options="assignableTags" />
          </a-form-item>
        </section>
        <a-space wrap>
          <a-button :disabled="form.rules.length >= 100" @click="add">{{ t('btClassifier.add') }}</a-button>
          <a-button type="primary" @click="run('save')">{{ t('common.save') }}</a-button>
        </a-space>
        <div class="tools">
          <div>
            <h3>{{ t('btClassifier.preview') }}</h3>
            <a-input v-model="sample" :placeholder="t('btClassifier.sample')" />
            <a-input-number v-model="size" :precision="0" :min="0">
              <template #prefix>{{ t('btClassifier.size') }}</template>
            </a-input-number>
            <a-button :disabled="!sample.trim() || size == null" @click="run('preview')">{{ t('btClassifier.test') }}</a-button>
            <a-space v-if="preview" wrap>
              <a-tag v-for="tag in preview" :key="tag" :color="tag === DISCARDED_TAG ? 'red' : 'blue'">{{ tag }}</a-tag>
              <span v-if="!preview.length">{{ t('btClassifier.empty') }}</span>
            </a-space>
          </div>
          <div>
            <h3>{{ t('btClassifier.lookup') }}</h3>
            <a-input v-model="torrentId" :placeholder="t('btClassifier.id')" />
            <a-button :disabled="!/^[1-9]\d{0,18}$/.test(torrentId)" @click="run('lookup')">{{ t('btClassifier.search') }}</a-button>
            <a-space v-if="stored" wrap>
              <a-tag v-for="tag in stored" :key="tag" color="blue">{{ tag }}</a-tag>
              <span v-if="!stored.length">{{ t('btClassifier.empty') }}</span>
            </a-space>
          </div>
        </div>
      </a-form>
      <a-result v-else-if="!busy" status="error" :title="t('common.loadFailed')">
        <template #extra><a-button @click="load">{{ t('common.retry') }}</a-button></template>
      </a-result>
    </a-spin>
  </a-card>
</template>

<style scoped>
.classifier { margin-top: 16px; }
p { color: var(--color-text-3); }
.rule { padding: 16px 16px 0; border: 1px solid var(--color-border-2); border-radius: 6px; }
.rule, .controls { margin-bottom: 16px; }
.conditions, .tools { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); column-gap: 16px; }
.tools > div { display: flex; flex-direction: column; align-items: flex-start; gap: 8px; }
@media (max-width: 980px) { .tools { grid-template-columns: 1fr; } }
@media (max-width: 720px) { .conditions { grid-template-columns: 1fr; } }
</style>
