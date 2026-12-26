<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { IconLink, IconMessage, IconUserGroup, IconThunderbolt } from '@arco-design/web-vue/es/icon'
import {
  faGithub, faDiscord, faGoogle, faMicrosoft, faFacebook, faTelegram,
  faOpenid, faXTwitter, faQq, faWeixin, faSteam,
} from '@fortawesome/free-brands-svg-icons'

const props = defineProps<{ instance: string; brand?: string | null; name?: string; url?: string | null }>()
const failed = ref(false)
watch(() => props.url, () => { failed.value = false })
const brands: Record<string, typeof faGithub> = {
  github: faGithub, discord: faDiscord, google: faGoogle, microsoft: faMicrosoft,
  facebook: faFacebook, telegram: faTelegram, x: faXTwitter, qq: faQq,
  wechat: faWeixin, steam: faSteam, oidc: faOpenid, openid: faOpenid, openid2: faOpenid,
}
const aliases: Record<string, string> = {
  ms: 'microsoft', azure: 'microsoft', entra: 'microsoft', tg: 'telegram',
  twitter: 'x', fb: 'facebook', weixin: 'wechat', 微信: 'wechat', 爱发电: 'afdian',
}
const platform = computed(() => {
  const candidates = [props.brand, props.instance, props.name]
  for (const value of candidates) {
    const first = value?.toLowerCase().split(/[-_\s]/)[0]
    if (!first) continue
    const id = aliases[first] ?? first
    if (Object.hasOwn(brands, id) || ['afdian', 'ldap', 'flarum'].includes(id)) return id
  }
  return ''
})
const glyph = computed(() => brands[platform.value]?.icon)
</script>

<template>
  <span class="provider-icon" :data-brand="platform" aria-hidden="true">
    <img v-if="url?.startsWith('https://') && !failed" :src="url" alt="" referrerpolicy="no-referrer" @error="failed = true" />
    <svg v-else-if="glyph" :viewBox="[0, 0, glyph[0], glyph[1]].join(' ')" fill="currentColor">
      <path :d="String(glyph[4])" />
    </svg>
    <IconMessage v-else-if="platform === 'flarum'" />
    <IconThunderbolt v-else-if="platform === 'afdian'" />
    <IconUserGroup v-else-if="platform === 'ldap'" />
    <IconLink v-else />
  </span>
</template>

<style scoped>
.provider-icon {
  display: inline-flex;
  flex: none;
  align-items: center;
  justify-content: center;
  width: 20px;
  height: 20px;
  font-size: 18px;
}
.provider-icon > * { width: 18px; height: 18px; object-fit: contain; }
</style>
