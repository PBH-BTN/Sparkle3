<script setup lang="ts">
import { computed, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { useRouter } from 'vue-router'
import { Message } from '@arco-design/web-vue'
import {
  IconClose,
  IconEye,
  IconLock,
  IconRefresh,
  IconSwap,
} from '@arco-design/web-vue/es/icon'
import type {
  SignaturePrivacyState,
  SignatureSlotSchema,
  SignatureTemplateSummary,
  SignatureVariableCategory,
  SignatureVariableDefinition,
  SignatureVariableType,
} from '@/api/types'

const props = defineProps<{
  template: SignatureTemplateSummary
  variables: SignatureVariableDefinition[]
  privacy: SignaturePrivacyState
  modelValue: Record<string, string>
  previewDataUri: string | null
  previewLoading: boolean
}>()

const emit = defineEmits<{
  (e: 'update:modelValue', value: Record<string, string>): void
  (e: 'refresh-preview'): void
}>()

const { t } = useI18n()
const router = useRouter()

const viewMode = ref<'edit' | 'preview'>('edit')
const draggingVarKey = ref<string | null>(null)
const draggingFromSlot = ref<string | null>(null)
const selectedVarKey = ref<string | null>(null)
const hoveredSlotKey = ref<string | null>(null)

const variableMap = computed(() => {
  const map = new Map<string, SignatureVariableDefinition>()
  for (const v of props.variables) map.set(v.key, v)
  return map
})

const groupedVariables = computed(() => {
  const order: SignatureVariableCategory[] = ['USER', 'CAREER', 'VISITOR', 'SIGNATURE_STATS']
  return order
    .map((category) => ({
      category,
      items: props.variables.filter((v) => v.category === category),
    }))
    .filter((g) => g.items.length > 0)
})

const activeVariable = computed(() => {
  const key = draggingVarKey.value ?? selectedVarKey.value
  return key ? (variableMap.value.get(key) ?? null) : null
})

const privacyIssueFor = (variable: SignatureVariableDefinition): string | null => {
  switch (variable.privacyRequirement) {
    case 'NONE':
      return null
    case 'NICKNAME_PUBLIC':
      if (!props.privacy.nicknameApproved) return 'NICKNAME_NOT_APPROVED'
      if (props.privacy.usernameVisibility !== 'FULL') return 'NICKNAME_BLURRED'
      return null
    case 'AVATAR_PUBLIC':
      if (!props.privacy.avatarApproved) return 'AVATAR_NOT_APPROVED'
      if (props.privacy.avatarVisibility === 'HIDDEN') return 'AVATAR_HIDDEN'
      if (props.privacy.avatarVisibility === 'BLURRED') return 'AVATAR_BLURRED'
      return null
    case 'POINTS_PUBLIC':
      return props.privacy.pointsVisibility === 'SHOW' ? null : 'POINTS_HIDDEN'
    case 'CAREER_PUBLIC':
      return props.privacy.lifetimeTrafficVisibility === 'SHOW' ? null : 'CAREER_HIDDEN'
  }
}

const activePrivacyWarnings = computed(() => {
  const list: Array<{ slotKey: string; variableKey: string; reason: string }> = []
  for (const [slotKey, varKey] of Object.entries(props.modelValue)) {
    const def = variableMap.value.get(varKey)
    if (!def) continue
    const reason = privacyIssueFor(def)
    if (reason) list.push({ slotKey, variableKey: varKey, reason })
  }
  return list
})

function isCompatible(slot: SignatureSlotSchema, variable: SignatureVariableDefinition | null): boolean {
  if (!variable) return false
  return slot.allowedTypes.includes(variable.type)
}

function typeColor(type: SignatureVariableType): string {
  switch (type) {
    case 'TEXT':
      return 'arcoblue'
    case 'NUMBER':
      return 'green'
    case 'BYTES':
      return 'purple'
    case 'DURATION':
      return 'orangered'
    case 'IMAGE':
      return 'cyan'
  }
}

function varLabel(key: string): string {
  const i18nKey = `signatures.variables.${key}`
  return t(i18nKey)
}

function typeLabel(type: SignatureVariableType): string {
  return t(`signatures.types.${type}`)
}

function onVarDragStart(event: DragEvent, varKey: string) {
  draggingVarKey.value = varKey
  draggingFromSlot.value = null
  if (event.dataTransfer) {
    event.dataTransfer.effectAllowed = 'copy'
    event.dataTransfer.setData('text/plain', varKey)
  }
}

function onSlotDragStart(event: DragEvent, slotKey: string) {
  const varKey = props.modelValue[slotKey]
  if (!varKey) return
  draggingVarKey.value = varKey
  draggingFromSlot.value = slotKey
  if (event.dataTransfer) {
    event.dataTransfer.effectAllowed = 'move'
    event.dataTransfer.setData('text/plain', varKey)
  }
}

function onDragEnd() {
  draggingVarKey.value = null
  draggingFromSlot.value = null
  hoveredSlotKey.value = null
}

function onSlotDragOver(event: DragEvent, slot: SignatureSlotSchema) {
  const def = activeVariable.value
  if (isCompatible(slot, def)) {
    event.preventDefault()
    if (event.dataTransfer) {
      event.dataTransfer.dropEffect = draggingFromSlot.value ? 'move' : 'copy'
    }
  }
  hoveredSlotKey.value = slot.slotKey
}

function onSlotDrop(event: DragEvent, targetSlot: SignatureSlotSchema) {
  event.preventDefault()
  const droppedKey = draggingVarKey.value || event.dataTransfer?.getData('text/plain') || ''
  const sourceSlotKey = draggingFromSlot.value
  onDragEnd()

  const def = variableMap.value.get(droppedKey)
  if (!def) return
  if (!isCompatible(targetSlot, def)) {
    Message.warning(
      t('signatures.editor.typeMismatch', {
        slot: targetSlot.label,
        types: targetSlot.allowedTypes.map(typeLabel).join(' / '),
      }),
    )
    return
  }

  const next = { ...props.modelValue }
  if (sourceSlotKey && sourceSlotKey !== targetSlot.slotKey) {
    const sourceSlot = props.template.slots.find((s) => s.slotKey === sourceSlotKey)
    const displacedKey = next[targetSlot.slotKey]
    const displacedDef = displacedKey ? variableMap.value.get(displacedKey) ?? null : null
    if (displacedKey && sourceSlot && isCompatible(sourceSlot, displacedDef)) {
      next[sourceSlotKey] = displacedKey
    } else {
      delete next[sourceSlotKey]
    }
  }
  next[targetSlot.slotKey] = droppedKey
  emit('update:modelValue', next)
}

function onSlotClick(slot: SignatureSlotSchema) {
  if (!selectedVarKey.value) return
  const def = variableMap.value.get(selectedVarKey.value) ?? null
  if (!def) return
  if (!isCompatible(slot, def)) {
    Message.warning(
      t('signatures.editor.typeMismatch', {
        slot: slot.label,
        types: slot.allowedTypes.map(typeLabel).join(' / '),
      }),
    )
    return
  }
  emit('update:modelValue', { ...props.modelValue, [slot.slotKey]: def.key })
  selectedVarKey.value = null
}

function clearSlot(slotKey: string) {
  const next = { ...props.modelValue }
  delete next[slotKey]
  emit('update:modelValue', next)
}

function slotStyle(slot: SignatureSlotSchema) {
  return {
    left: `${slot.layout.x}%`,
    top: `${slot.layout.y}%`,
    width: `${slot.layout.width}%`,
    height: `${slot.layout.height}%`,
  }
}

function slotStateClass(slot: SignatureSlotSchema) {
  const def = activeVariable.value
  const boundKey = props.modelValue[slot.slotKey]
  const boundDef = boundKey ? variableMap.value.get(boundKey) ?? null : null
  return {
    'slot-filled': Boolean(boundKey),
    'slot-allowed': Boolean(def && isCompatible(slot, def)),
    'slot-forbidden': Boolean(def && !isCompatible(slot, def)),
    'slot-hover': hoveredSlotKey.value === slot.slotKey && Boolean(def && isCompatible(slot, def)),
    'slot-warning': Boolean(boundDef && privacyIssueFor(boundDef)),
  }
}
</script>

<template>
  <div class="sig-editor">
    <a-alert v-if="activePrivacyWarnings.length > 0" type="warning" class="privacy-alert">
      <div class="privacy-alert-row">
        <span>
          {{ t('signatures.editor.privacyWarningSummary', { count: activePrivacyWarnings.length }) }}
        </span>
        <a-button size="mini" type="primary" status="warning" @click="router.push('/user/settings/privacy')">
          {{ t('signatures.editor.openPrivacySettings') }}
        </a-button>
      </div>
    </a-alert>

    <div class="sig-editor-toolbar">
      <a-radio-group v-model="viewMode" type="button" size="small">
        <a-radio value="edit">
          <IconSwap /> {{ t('signatures.editor.slotMode') }}
        </a-radio>
        <a-radio value="preview">
          <IconEye /> {{ t('signatures.editor.previewMode') }}
        </a-radio>
      </a-radio-group>
      <span v-if="selectedVarKey" class="select-hint">
        {{ t('signatures.editor.clickSlotHint', { name: varLabel(selectedVarKey) }) }}
        <a-link @click="selectedVarKey = null">{{ t('common.cancel') }}</a-link>
      </span>
      <a-button size="small" :loading="previewLoading" @click="emit('refresh-preview')">
        <template #icon><IconRefresh /></template>
        {{ t('signatures.editor.refreshPreview') }}
      </a-button>
    </div>

    <div class="sig-editor-grid">
      <aside class="palette-panel">
        <div class="palette-title">{{ t('signatures.editor.paletteTitle') }}</div>
        <div class="palette-desc">{{ t('signatures.editor.paletteHint') }}</div>

        <div v-for="group in groupedVariables" :key="group.category" class="palette-group">
          <div class="palette-group-title">{{ t(`signatures.categories.${group.category}`) }}</div>
          <div class="palette-items">
            <button
              v-for="item in group.items"
              :key="item.key"
              type="button"
              class="var-chip"
              :class="{ 'var-chip-selected': selectedVarKey === item.key }"
              draggable="true"
              @dragstart="onVarDragStart($event, item.key)"
              @dragend="onDragEnd"
              @click="selectedVarKey = selectedVarKey === item.key ? null : item.key"
            >
              <span class="var-chip-name">{{ varLabel(item.key) }}</span>
              <span class="var-chip-meta">
                <a-tag size="small" :color="typeColor(item.type)">{{ typeLabel(item.type) }}</a-tag>
                <a-tooltip v-if="privacyIssueFor(item)" :content="t(`signatures.privacyReasons.${privacyIssueFor(item)}`)">
                  <IconLock class="privacy-icon" />
                </a-tooltip>
              </span>
            </button>
          </div>
        </div>
      </aside>

      <section class="canvas-panel">
        <div class="canvas-meta">
          <span>{{ template.name }}</span>
          <span class="canvas-dims">{{ template.width }} × {{ template.height }} px</span>
        </div>

        <div
          class="canvas-stage"
          :style="{ aspectRatio: `${template.width} / ${template.height}` }"
        >
          <img
            v-if="previewDataUri"
            :src="previewDataUri"
            :alt="template.name"
            class="canvas-bg-img"
            :class="{ 'canvas-bg-dimmed': viewMode === 'edit' }"
          />
          <div v-else class="canvas-wireframe">
            <span>{{ t('signatures.editor.noPreviewYet') }}</span>
          </div>

          <div v-if="viewMode === 'edit'" class="slot-layer">
            <div
              v-for="slot in template.slots"
              :key="slot.slotKey"
              class="slot-zone"
              :class="slotStateClass(slot)"
              :style="slotStyle(slot)"
              :draggable="Boolean(modelValue[slot.slotKey])"
              :title="`${slot.label} (${slot.allowedTypes.map(typeLabel).join(' / ')})`"
              @dragstart="onSlotDragStart($event, slot.slotKey)"
              @dragend="onDragEnd"
              @dragover="onSlotDragOver($event, slot)"
              @dragleave="hoveredSlotKey = null"
              @drop="onSlotDrop($event, slot)"
              @click="onSlotClick(slot)"
            >
              <div class="slot-head">
                <span class="slot-label">{{ slot.label }}</span>
                <span v-if="slot.required" class="slot-req">*</span>
              </div>
              <div v-if="modelValue[slot.slotKey]" class="slot-bound">
                <span class="slot-bound-name">{{ varLabel(modelValue[slot.slotKey]!) }}</span>
                <a-tooltip
                  v-if="variableMap.get(modelValue[slot.slotKey]!) && privacyIssueFor(variableMap.get(modelValue[slot.slotKey]!)!)"
                  :content="t(`signatures.privacyReasons.${privacyIssueFor(variableMap.get(modelValue[slot.slotKey]!)!)}`)"
                >
                  <IconLock class="privacy-icon" />
                </a-tooltip>
                <button
                  type="button"
                  class="slot-clear"
                  :aria-label="t('signatures.editor.clearSlot')"
                  @click.stop="clearSlot(slot.slotKey)"
                >
                  <IconClose />
                </button>
              </div>
              <div v-else class="slot-empty">
                {{ slot.allowedTypes.map(typeLabel).join(' / ') }}
              </div>
            </div>
          </div>
        </div>
      </section>
    </div>
  </div>
</template>

<style scoped>
.sig-editor {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.privacy-alert-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}

.sig-editor-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}

.select-hint {
  font-size: 13px;
  color: var(--color-text-2);
}

.sig-editor-grid {
  display: grid;
  grid-template-columns: minmax(220px, 280px) 1fr;
  gap: 16px;
  align-items: start;
}

.palette-panel {
  border: 1px solid var(--color-border-2);
  border-radius: 10px;
  padding: 12px;
  background: var(--color-bg-2);
  max-height: 500px;
  overflow-y: auto;
}

.palette-title {
  font-weight: 600;
  color: var(--color-text-1);
}

.palette-desc {
  font-size: 12px;
  color: var(--color-text-3);
  margin: 4px 0 10px;
}

.palette-group {
  margin-top: 10px;
}

.palette-group-title {
  font-size: 12px;
  font-weight: 600;
  color: var(--color-text-2);
  margin-bottom: 6px;
}

.palette-items {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.var-chip {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 6px;
  width: 100%;
  padding: 6px 8px;
  border: 1px solid var(--color-border-2);
  border-radius: 8px;
  background: var(--color-bg-1);
  color: var(--color-text-1);
  cursor: grab;
  text-align: left;
  font-size: 12px;
  transition: border-color 0.15s, background 0.15s;
}

.var-chip:hover {
  border-color: rgb(var(--primary-6));
}

.var-chip-selected {
  border-color: rgb(var(--primary-6));
  background: var(--color-primary-light-1);
}

.var-chip-name {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.var-chip-meta {
  display: flex;
  align-items: center;
  gap: 4px;
  flex-shrink: 0;
}

.privacy-icon {
  color: rgb(var(--warning-6));
  font-size: 13px;
}

.canvas-panel {
  border: 1px solid var(--color-border-2);
  border-radius: 10px;
  padding: 12px;
  background: var(--color-bg-2);
}

.canvas-meta {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 10px;
  font-size: 13px;
  font-weight: 600;
}

.canvas-dims {
  font-weight: 400;
  color: var(--color-text-3);
  font-size: 12px;
}

.canvas-stage {
  position: relative;
  width: 100%;
  max-width: 720px;
  margin: 0 auto;
  border-radius: 12px;
  overflow: hidden;
  background: linear-gradient(135deg, #0f172a, #1e293b);
  border: 1px solid var(--color-border-3);
}

.canvas-bg-img {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  object-fit: contain;
  display: block;
}

.canvas-bg-dimmed {
  opacity: 0.4;
}

.canvas-wireframe {
  position: absolute;
  inset: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  color: rgba(226, 232, 240, 0.55);
  font-size: 12px;
}

.slot-layer {
  position: absolute;
  inset: 0;
}

.slot-zone {
  position: absolute;
  border: 1.5px dashed rgba(148, 163, 184, 0.75);
  border-radius: 8px;
  padding: 4px 6px;
  background: rgba(15, 23, 42, 0.72);
  color: #f8fafc;
  display: flex;
  flex-direction: column;
  justify-content: center;
  gap: 2px;
  overflow: hidden;
  transition: border-color 0.15s, background 0.15s, opacity 0.15s;
}

.slot-filled {
  border-style: solid;
  border-color: rgba(56, 189, 248, 0.8);
  cursor: grab;
}

.slot-allowed {
  border-color: rgb(var(--success-6));
  background: rgba(22, 163, 74, 0.28);
  cursor: pointer;
}

.slot-hover {
  background: rgba(22, 163, 74, 0.48);
}

.slot-forbidden {
  opacity: 0.35;
  cursor: not-allowed;
}

.slot-warning {
  border-color: rgb(var(--warning-6));
}

.slot-head {
  display: flex;
  align-items: center;
  gap: 2px;
  font-size: 10px;
  color: #cbd5e1;
  line-height: 1.1;
}

.slot-label {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.slot-req {
  color: rgb(var(--danger-5));
}

.slot-bound {
  display: flex;
  align-items: center;
  gap: 4px;
  min-width: 0;
}

.slot-bound-name {
  font-size: 11px;
  font-weight: 600;
  color: #fff;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  flex: 1;
}

.slot-clear {
  background: transparent;
  border: none;
  color: #cbd5e1;
  cursor: pointer;
  padding: 0;
  display: inline-flex;
  align-items: center;
  flex-shrink: 0;
}

.slot-clear:hover {
  color: #fff;
}

.slot-empty {
  font-size: 10px;
  color: #94a3b8;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

@media (max-width: 980px) {
  .sig-editor-grid {
    grid-template-columns: 1fr;
  }
  .palette-panel {
    max-height: 260px;
  }
}
</style>
