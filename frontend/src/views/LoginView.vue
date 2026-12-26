<script setup lang="ts">
import { directoryLogin } from '@/api'
import { loginButtons } from '@/api/admin'
import type { LoginButton } from '@/api/adminTypes'
import { ref, onMounted } from 'vue'
import { IconFire, IconLock } from '@arco-design/web-vue/es/icon'
import { useI18n } from 'vue-i18n'
import SocialLoginButton from '@/components/SocialLoginButton.vue'
import ThemeSwitcher from '@/components/ThemeSwitcher.vue'
import LanguageSwitcher from '@/components/LanguageSwitcher.vue'

const { t } = useI18n()
const redirecting = ref('')

const buttons = ref<LoginButton[]>([])
const loading = ref(false)
async function load() {
  loading.value = true
  try {
    buttons.value = await loginButtons()
  } finally {
    loading.value = false
  }
}
const directory = new URLSearchParams(location.search).get('directory')
const username = ref('')
const password = ref('')
async function submitDirectory() {
  if (!directory || redirecting.value) return
  redirecting.value = 'directory'
  try {
    const { url } = await directoryLogin(directory, username.value, password.value)
    window.location.assign(url)
  } finally {
    password.value = ''
    redirecting.value = ''
  }
}
onMounted(() => { if (!directory) void load() })

function login(key: string) {
  if (redirecting.value) return
  redirecting.value = key
  try {
    window.location.assign('/login/social/' + encodeURIComponent(key))
  } catch {
    redirecting.value = ''
  }
}
</script>

<template>
  <main class="login-page">
    <div class="login-language">
      <ThemeSwitcher />
      <LanguageSwitcher />
    </div>
    <section class="login-panel">
      <div class="login-brand">
        <span class="login-logo"><IconFire /></span>
        <span>{{ t('app.title') }}</span>
      </div>

      <div class="login-heading">
        <h1>{{ t('auth.title') }}</h1>
        <p>{{ t('auth.description') }}</p>
      </div>

      <a-form v-if="directory" :model="{ username, password }" layout="vertical" @submit-success="submitDirectory">
        <a-form-item :label="t('social.username')"><a-input v-model="username" autocomplete="username" /></a-form-item>
        <a-form-item :label="t('social.password')"><a-input-password v-model="password" autocomplete="current-password" /></a-form-item>
        <a-button type="primary" long html-type="submit" :loading="!!redirecting" :disabled="!username || !password">
          {{ t('social.signIn') }}
        </a-button>
      </a-form>
      <div v-else class="providers">
        <SocialLoginButton
          v-for="button in buttons"
          :key="button.key"
          :button="button"
          :loading="redirecting === button.key"
          :disabled="!!redirecting"
          @click="login(button.key)"
        />
      </div>

      <a-spin v-if="loading" />
      <a-button v-else-if="!directory && !buttons.length" @click="load">{{ t('common.retry') }}</a-button>
      <p v-if="buttons.length === 1 && buttons[0]?.key === 'github'" class="security-note">
        <IconLock />
        {{ t('auth.securityNote') }}
      </p>
    </section>
  </main>
</template>

<style scoped>
.login-page {
  position: relative;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  min-height: 100vh;
  padding: 68px 20px 32px;
  overflow: hidden;
  background:
    radial-gradient(circle at 10% 10%, var(--color-primary-light-1) 0, transparent 32%),
    radial-gradient(circle at 90% 80%, var(--color-primary-light-1) 0, transparent 30%),
    var(--color-fill-2);
}

.login-language {
  position: absolute;
  top: 20px;
  right: 24px;
}

.login-panel {
  width: min(460px, 100%);
  padding: 40px;
  background: var(--color-bg-2);
  border: 1px solid var(--color-border-2);
  border-radius: var(--app-radius);
  box-shadow: 0 12px 40px rgb(0 0 0 / 8%);
}

.login-brand {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 24px;
  color: var(--color-text-2);
  font-size: 14px;
  font-weight: 600;
}

.login-logo {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 38px;
  height: 38px;
  color: white;
  font-size: 20px;
  background: rgb(var(--primary-6));
  border-radius: var(--app-radius);
}

.login-heading h1 {
  margin: 0 0 8px;
  color: var(--color-text-1);
  font-size: 26px;
  font-weight: 600;
  line-height: 1.3;
}



.login-heading p {
  margin: 0 0 28px;
  color: var(--color-text-3);
  line-height: 1.7;
}

.providers { display: grid; gap: 12px; grid-template-columns: minmax(0, 1fr); }

.security-note {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  margin: 20px 0 0;
  color: var(--color-text-3);
  font-size: 12px;
  line-height: 1.6;
}

.security-note svg {
  flex: 0 0 auto;
  margin-top: 2px;
}

@media (max-width: 520px) {
  .login-panel {
    padding: 28px 22px;
  }

  .login-heading h1 {
    font-size: 25px;
  }
}
</style>
