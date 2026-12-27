import { fileURLToPath, URL } from 'node:url'
import sourcemapUploader from '@faststats/sourcemap-uploader-plugin/vite'
import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'
import Components from 'unplugin-vue-components/vite'
import { ArcoResolver } from 'unplugin-vue-components/resolvers'

const sourcemapKey = process.env.FASTSTATS_SOURCEMAP_KEY

export default defineConfig({
  plugins: [
    vue(),
    {
      name: 'sparkle-chunk-list',
      apply: 'build',
      transformIndexHtml: {
        order: 'post',
        handler(_, { bundle }) {
          if (!bundle) return
          const files = Object.keys(bundle).filter(file => /\.(js|css)$/.test(file))
          const priority = (file: string) => {
            if (/^assets\/Admin/.test(file)) return 2
            return /View-/.test(file) ? 1 : 0
          }
          files.sort((a, b) => priority(a) - priority(b))
          return [{
            tag: 'script',
            attrs: { type: 'application/json', id: 'chunk-list' },
            children: JSON.stringify(files).replaceAll('<', '\\u003c'),
            injectTo: 'body',
          }]
        },
      },
    },
    Components({
      resolvers: [
        ArcoResolver({
          sideEffect: true,
        }),
      ],
      dts: 'src/components.d.ts',
    }),
    sourcemapUploader({
      authToken: sourcemapKey,
      enabled: !!sourcemapKey,
      deleteAfterUpload: true,
    }),
  ],
  resolve: {
    alias: {
      '@': fileURLToPath(new URL('./src', import.meta.url)),
    },
  },
  server: {
    host: '0.0.0.0',
    port: 5173,
    proxy: {
      '/api': 'http://localhost:7799',
      '/oauth2': 'http://localhost:7799',
      '/login/oauth2': 'http://localhost:7799',
      '/user/avatar': 'http://localhost:7799',
      '/ping': {
        target: 'http://localhost:7799',
        bypass(request) {
          if (request.url?.split('?')[0] === '/ping/queryIp/widget') {
            return '/index.html'
          }
        },
      },
    },
  },
  build: {
    outDir: '../build/generated/frontend',
    emptyOutDir: true,
    sourcemap: sourcemapKey ? 'hidden' : false,
    chunkSizeWarningLimit: 900,
    rollupOptions: {
      output: {
        entryFileNames: 'assets/[name]-[hash].js',
        chunkFileNames: 'assets/[name]-[hash].js',
        assetFileNames: 'assets/[name]-[hash][extname]',
      },
    },
  },
})
