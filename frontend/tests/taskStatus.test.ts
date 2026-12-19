import assert from 'node:assert/strict'
import test from 'node:test'
import { taskStateKey, taskPriority } from '../src/utils/taskStatus.ts'

const task = { enabled: true, runningCount: 0, scheduleError: null, lastResult: null }

test('normal skips and disabled tasks do not need attention', () => {
  const skipped = { ...task, lastResult: 'SKIPPED' as const }
  assert.equal(taskStateKey(skipped), 'skipped')
  assert.equal(taskStateKey({ ...skipped, enabled: false }), 'disabled')
  assert.equal(taskStateKey({ ...skipped, enabled: false, scheduleError: 'invalid' }), 'failed')
})

test('order failures, skips, healthy tasks and inactive tasks, preserving ties', () => {
  const tasks = [task, { ...task, lastResult: 'SUCCESS' }, { ...task, runningCount: 1 },
    { ...task, lastResult: 'SKIPPED' }, { ...task, lastResult: 'FAILED' }, { ...task, enabled: false }] as const
  assert.deepEqual(tasks.map(taskStateKey).sort((a, b) => taskPriority[a] - taskPriority[b]),
    ['failed', 'skipped', 'success', 'running', 'idle', 'disabled'])
})
