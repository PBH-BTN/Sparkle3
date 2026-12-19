import type { BackgroundTaskStatus } from '@/api/adminTypes'

export const taskPriority = {
  failed: 0,
  skipped: 1,
  success: 2,
  running: 2,
  disabled: 3,
  idle: 3,
}

export function taskStateKey(
  task: Pick<BackgroundTaskStatus, 'enabled' | 'scheduleError' | 'runningCount' | 'lastResult'>,
): keyof typeof taskPriority {
  if (task.scheduleError) return 'failed'
  if (task.runningCount > 0) return 'running'
  if (!task.enabled) return 'disabled'
  if (task.lastResult === 'FAILED') return 'failed'
  if (task.lastResult === 'SKIPPED') return 'skipped'
  if (task.lastResult === 'SUCCESS') return 'success'
  return 'idle'
}
