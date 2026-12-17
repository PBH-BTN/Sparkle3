<script setup lang="ts">
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import { IconDelete, IconFolderAdd, IconPlus } from '@arco-design/web-vue/es/icon'
import type {
  RetentionConditionOperator,
  RetentionFilterNode,
  RetentionTargetType,
} from '@/api/adminTypes'

defineOptions({ name: 'RetentionFilterNodeEditor' })

interface FieldOption {
  value: string
  kind: 'TEXT' | 'NUMERIC'
}

const MAX_DEPTH = 4
const MAX_CONDITIONS = 20

const props = withDefaults(
  defineProps<{
    node: RetentionFilterNode
    targetType: RetentionTargetType
    depth?: number
    totalConditions: number
    removable?: boolean
  }>(),
  {
    depth: 1,
    removable: false,
  },
)

const emit = defineEmits<{
  remove: []
}>()

const { t } = useI18n()

const fields = computed<FieldOption[]>(() =>
  props.targetType === 'BAN_HISTORY'
    ? [
        { value: 'peer_id', kind: 'TEXT' },
        { value: 'peer_client_name', kind: 'TEXT' },
        { value: 'module_name', kind: 'TEXT' },
        { value: 'rule', kind: 'TEXT' },
      ]
    : [
        { value: 'peer_id', kind: 'TEXT' },
        { value: 'peer_client_name', kind: 'TEXT' },
        { value: 'to_peer_traffic', kind: 'NUMERIC' },
        { value: 'from_peer_traffic', kind: 'NUMERIC' },
        { value: 'to_peer_traffic_offset', kind: 'NUMERIC' },
        { value: 'from_peer_traffic_offset', kind: 'NUMERIC' },
      ],
)

const textOperators: RetentionConditionOperator[] = [
  'EQUALS',
  'NOT_EQUALS',
  'PREFIX',
  'CONTAINS',
  'NOT_CONTAINS',
  'IS_EMPTY',
  'IS_NOT_EMPTY',
]

const numericOperators: RetentionConditionOperator[] = [
  'EQUALS',
  'NOT_EQUALS',
  'GREATER_THAN',
  'GREATER_THAN_OR_EQUAL',
  'LESS_THAN',
  'LESS_THAN_OR_EQUAL',
]

function fieldKind(field: string | null | undefined): 'TEXT' | 'NUMERIC' {
  return fields.value.find((item) => item.value === field)?.kind ?? 'TEXT'
}

function operatorsFor(field: string | null | undefined): RetentionConditionOperator[] {
  return fieldKind(field) === 'NUMERIC' ? numericOperators : textOperators
}

function needsValue(operator: string | undefined): boolean {
  return operator !== 'IS_EMPTY' && operator !== 'IS_NOT_EMPTY'
}

function defaultCaseSensitive(field: string | null | undefined): boolean {
  return field === 'peer_id' || field === 'module_name'
}

function onFieldChange(child: RetentionFilterNode, nextField: string) {
  child.field = nextField
  const allowed = operatorsFor(nextField)
  if (!allowed.includes(child.operator as RetentionConditionOperator)) {
    child.operator = allowed[0]
  }
  if (fieldKind(nextField) === 'NUMERIC') {
    child.caseSensitive = null
    if (!child.value || !/^-?\d+$/.test(child.value.trim())) {
      child.value = '0'
    }
  } else {
    child.caseSensitive = defaultCaseSensitive(nextField)
    if (!needsValue(child.operator)) {
      child.value = null
    }
  }
}

function onOperatorChange(child: RetentionFilterNode, nextOperator: string) {
  child.operator = nextOperator
  if (!needsValue(nextOperator)) {
    child.value = null
    child.caseSensitive = null
  } else if (fieldKind(child.field) === 'NUMERIC' && (!child.value || !/^-?\d+$/.test(child.value.trim()))) {
    child.value = '0'
  }
}

function addCondition() {
  if (props.totalConditions >= MAX_CONDITIONS) return
  if (!props.node.children) {
    props.node.children = []
  }
  const firstField = fields.value[0]
  props.node.children.push({
    type: 'CONDITION',
    field: firstField.value,
    operator: firstField.kind === 'NUMERIC' ? 'EQUALS' : 'PREFIX',
    value: firstField.kind === 'NUMERIC' ? '0' : '',
    caseSensitive: firstField.kind === 'TEXT' ? defaultCaseSensitive(firstField.value) : null,
  })
}

function addGroup() {
  if (props.depth >= MAX_DEPTH || props.totalConditions >= MAX_CONDITIONS) return
  if (!props.node.children) {
    props.node.children = []
  }
  const firstField = fields.value[0]
  props.node.children.push({
    type: 'GROUP',
    operator: props.node.operator === 'AND' ? 'OR' : 'AND',
    children: [
      {
        type: 'CONDITION',
        field: firstField.value,
        operator: firstField.kind === 'NUMERIC' ? 'EQUALS' : 'PREFIX',
        value: firstField.kind === 'NUMERIC' ? '0' : '',
        caseSensitive: firstField.kind === 'TEXT' ? defaultCaseSensitive(firstField.value) : null,
      },
    ],
  })
}

function removeChild(index: number) {
  props.node.children?.splice(index, 1)
}
</script>

<template>
  <div class="filter-group" :class="{ nested: depth > 1 }">
    <div class="group-header">
      <div class="group-logic">
        <a-radio-group v-model="node.operator" type="button" size="small">
          <a-radio value="AND">{{ t('admin.retentionRules.logic.AND') }}</a-radio>
          <a-radio value="OR">{{ t('admin.retentionRules.logic.OR') }}</a-radio>
        </a-radio-group>
        <span class="group-hint">
          {{
            node.operator === 'AND'
              ? t('admin.retentionRules.logicHint.AND')
              : t('admin.retentionRules.logicHint.OR')
          }}
        </span>
      </div>

      <div class="group-actions">
        <a-button
          size="mini"
          :disabled="totalConditions >= MAX_CONDITIONS"
          @click="addCondition"
        >
          <template #icon><IconPlus /></template>
          {{ t('admin.retentionRules.addCondition') }}
        </a-button>
        <a-button
          v-if="depth < MAX_DEPTH"
          size="mini"
          :disabled="totalConditions >= MAX_CONDITIONS"
          @click="addGroup"
        >
          <template #icon><IconFolderAdd /></template>
          {{ t('admin.retentionRules.addGroup') }}
        </a-button>
        <a-button
          v-if="removable"
          size="mini"
          status="danger"
          type="text"
          @click="emit('remove')"
        >
          <template #icon><IconDelete /></template>
        </a-button>
      </div>
    </div>

    <div v-if="!node.children?.length" class="empty-group">
      {{
        depth === 1
          ? t('admin.retentionRules.emptyRootHint')
          : t('admin.retentionRules.emptyNestedHint')
      }}
    </div>

    <div v-else class="group-children">
      <template v-for="(child, index) in node.children" :key="index">
        <RetentionFilterNodeEditor
          v-if="child.type === 'GROUP'"
          :node="child"
          :target-type="targetType"
          :depth="depth + 1"
          :total-conditions="totalConditions"
          removable
          @remove="removeChild(index)"
        />
        <div v-else class="condition-row">
          <a-select
            :model-value="child.field ?? fields[0].value"
            size="small"
            class="cond-field"
            @change="(value) => onFieldChange(child, String(value))"
          >
            <a-option
              v-for="fieldOption in fields"
              :key="fieldOption.value"
              :value="fieldOption.value"
            >
              {{ t(`admin.retentionRules.fields.${fieldOption.value}`) }}
            </a-option>
          </a-select>

          <a-select
            :model-value="child.operator"
            size="small"
            class="cond-operator"
            @change="(value) => onOperatorChange(child, String(value))"
          >
            <a-option
              v-for="op in operatorsFor(child.field)"
              :key="op"
              :value="op"
            >
              {{ t(`admin.retentionRules.operators.${op}`) }}
            </a-option>
          </a-select>

          <a-input
            v-if="needsValue(child.operator)"
            :model-value="child.value ?? ''"
            size="small"
            class="cond-value"
            :max-length="fieldKind(child.field) === 'NUMERIC' ? 20 : 512"
            :placeholder="
              fieldKind(child.field) === 'NUMERIC'
                ? t('admin.retentionRules.numericPlaceholder')
                : t('admin.retentionRules.textPlaceholder')
            "
            @update:model-value="(value) => (child.value = value)"
          />

          <a-checkbox
            v-if="fieldKind(child.field) === 'TEXT' && needsValue(child.operator)"
            :model-value="Boolean(child.caseSensitive)"
            class="cond-case"
            @change="(value) => (child.caseSensitive = Boolean(value))"
          >
            {{ t('admin.retentionRules.caseSensitive') }}
          </a-checkbox>

          <a-button
            size="mini"
            status="danger"
            type="text"
            class="cond-remove"
            @click="removeChild(index)"
          >
            <template #icon><IconDelete /></template>
          </a-button>
        </div>
      </template>
    </div>
  </div>
</template>

<style scoped>
.filter-group {
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding: 12px;
  background: var(--color-fill-1);
  border: 1px solid var(--color-border-2);
  border-radius: var(--app-radius);
}

.filter-group.nested {
  margin-left: 12px;
  background: var(--color-bg-2);
  border-left: 3px solid rgb(var(--primary-6));
}

.group-header {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.group-logic {
  display: inline-flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
}

.group-hint {
  color: var(--color-text-3);
  font-size: 12px;
}

.group-actions {
  display: inline-flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px;
}

.empty-group {
  padding: 8px 10px;
  color: var(--color-text-3);
  font-size: 12px;
  background: var(--color-bg-1);
  border: 1px dashed var(--color-border-3);
  border-radius: var(--app-radius);
}

.group-children {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.condition-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  padding: 8px;
  background: var(--color-bg-1);
  border: 1px solid var(--color-border-2);
  border-radius: var(--app-radius);
}

.cond-field {
  width: 170px;
  flex: 0 0 auto;
}

.cond-operator {
  width: 120px;
  flex: 0 0 auto;
}

.cond-value {
  flex: 1 1 180px;
  min-width: 140px;
}

.cond-case {
  flex: 0 0 auto;
  font-size: 12px;
}

.cond-remove {
  margin-left: auto;
}

@media (max-width: 720px) {
  .filter-group.nested {
    margin-left: 6px;
  }

  .cond-field,
  .cond-operator,
  .cond-value {
    width: 100%;
    flex: 1 1 100%;
  }
}
</style>
