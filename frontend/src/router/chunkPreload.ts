const concurrency = 4

export function scheduleChunkPreload() {
  if (document.readyState !== 'complete') {
    window.addEventListener('load', scheduleChunkPreload, { once: true })
    return
  }
  if (window.requestIdleCallback) {
    window.requestIdleCallback(preloadChunks, { timeout: 2000 })
  } else {
    setTimeout(preloadChunks, 200)
  }
}

function preloadChunks() {
  const list = document.getElementById('chunk-list')
  if (!list?.textContent) return
  const files: string[] = JSON.parse(list.textContent)
  list.remove()
  const loaded = new Set(performance.getEntriesByType('resource').map(entry => entry.name))
  const supportsModules = document.createElement('link').relList.supports('modulepreload')
  let next = 0
  let active = 0

  function pump() {
    while (!document.hidden && active < concurrency && next < files.length) {
      const href = import.meta.env.BASE_URL + files[next++]
      const url = new URL(href, document.baseURI).href
      if (loaded.has(url) || performance.getEntriesByName(url, 'resource').length ||
          document.querySelector(`link[href="${CSS.escape(href)}"]`)) continue

      const link = document.createElement('link')
      const style = href.endsWith('.css')
      link.rel = style || !supportsModules ? 'preload' : 'modulepreload'
      link.as = style ? 'style' : 'script'
      link.crossOrigin = ''
      link.fetchPriority = 'low'
      link.href = href
      link.onload = link.onerror = () => {
        link.remove()
        active--
        pump()
      }
      active++
      document.head.appendChild(link)
    }
    if (next === files.length) document.removeEventListener('visibilitychange', pump)
  }

  document.addEventListener('visibilitychange', pump)
  pump()
}
