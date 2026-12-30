<template>
  <div class="space-y-6">
    <!-- Unauthenticated State -->
    <UiCard v-if="!isLoggedIn" class="py-12 text-center max-w-lg mx-auto">
      <div class="w-13 h-13 rounded-2xl bg-[var(--md-sys-color-surface-container-low)] border border-[var(--app-color-outline-hairline)] flex items-center justify-center mx-auto mb-3.5 text-[var(--md-sys-color-on-surface-variant)]">
        <Icon name="profile" customClass="w-6 h-6" />
      </div>
      <h3 class="text-base font-semibold text-[var(--md-sys-color-on-surface)] mb-1">{{ t('common.notLoggedInTitle') }}</h3>
      <p class="text-[13px] text-[var(--app-color-on-surface-muted)] mb-5">{{ t('profile.loginPrompt') }}</p>
      <UiButton variant="primary" size="sm" @click="openLoginModal">{{ t('common.loginNow') }}</UiButton>
    </UiCard>

    <template v-else>
      <!-- Student Campus Card Style Profile (对标 Android MineScreen M3E Hero 卡) -->
      <UiBentoCard
        tone="primary"
        shape="hero"
        padding="lg"
        decor-shape="soft-burst"
        decor-position="top-right"
        :decor-size="136"
      >
        <div class="flex flex-col sm:flex-row items-start sm:items-center justify-between gap-5">
          <div class="flex items-center gap-4 sm:gap-5 min-w-0">
            <!-- Avatar / Photo -->
            <div
              v-if="userProfile.photoUrl"
              class="w-16 h-16 sm:w-20 sm:h-20 rounded-[var(--app-shape-bento)] bg-[var(--md-sys-color-surface-container-lowest)] flex items-center justify-center shrink-0 overflow-hidden"
            >
              <img
                :src="userProfile.photoUrl"
                :alt="t('profile.studentPhotoAlt')"
                class="w-full h-full object-cover"
              />
            </div>
            <UiOrganicIcon
              v-else
              shape="cookie"
              tone="primary-solid"
              size="xl"
              custom-class="sm:w-18 sm:h-18"
            >
              <span class="font-bold text-2xl leading-none">
                {{ userProfile.realName ? userProfile.realName.slice(0, 1) : 'S' }}
              </span>
            </UiOrganicIcon>

            <div class="min-w-0">
              <div class="flex items-center gap-2.5 flex-wrap">
                <h2 class="text-2xl font-bold tracking-tight">{{ userProfile.realName || t('profile.defaultStudentName') }}</h2>
                <span v-if="status" class="inline-flex items-center px-2.5 py-0.5 rounded-full text-[11.5px] font-semibold bg-current/12">
                  {{ status }}
                </span>
              </div>
              <div class="text-[13px] opacity-80 mt-1.5 flex flex-wrap gap-x-4 gap-y-1">
                <span>{{ t('auth.studentId') }} <span class="font-mono num-tabular font-semibold">{{ userProfile.studentNumber || studentNumber }}</span></span>
                <span v-if="userProfile.internalId">{{ t('profile.internalId') }} <span class="font-mono num-tabular font-semibold">{{ userProfile.internalId }}</span></span>
              </div>
              <div class="text-[13px] opacity-85 mt-1 truncate">
                {{ userProfile.college || t('profile.unknownCollege') }} · {{ userProfile.major || t('profile.unknownMajor') }} <span v-if="userProfile.className">({{ userProfile.className }})</span>
              </div>
            </div>
          </div>

          <div class="flex items-center gap-2.5 shrink-0 flex-wrap">
            <!-- Sync Profile Button -->
            <UiButton
              variant="secondary"
              size="sm"
              :loading="loading"
              @click="refreshProfile"
            >
              <template #prefix>
                <Icon name="refresh" customClass="w-3.5 h-3.5" />
              </template>
              {{ t('profile.syncProfile') }}
            </UiButton>

            <!-- Privacy Mask Switch Button -->
            <UiButton
              variant="primary"
              size="sm"
              @click="isMasked = !isMasked"
            >
              <template #prefix>
                <Icon :name="isMasked ? 'eye' : 'eye-off'" customClass="w-3.5 h-3.5" />
              </template>
              {{ isMasked ? t('profile.showFull') : t('profile.maskPrivacy') }}
            </UiButton>
          </div>
        </div>
      </UiBentoCard>

      <!-- Details Grid -->
      <div class="grid grid-cols-1 md:grid-cols-2 gap-5 sm:gap-6">
        <!-- Academic Status Info -->
        <UiCard :title="t('profile.detailsCardTitle')">
          <dl class="divide-y divide-[var(--app-color-outline-hairline)] text-[13px] -my-1">
            <div class="flex items-center justify-between gap-4 py-3">
              <dt class="text-[var(--app-color-on-surface-muted)]">{{ t('profile.studentType') }}</dt>
              <dd class="font-medium text-[var(--md-sys-color-on-surface)] text-right">{{ userProfile.studentType || t('profile.defaultStudentType') }}</dd>
            </div>
            <div class="flex items-center justify-between gap-4 py-3">
              <dt class="text-[var(--app-color-on-surface-muted)]">{{ t('profile.grade') }}</dt>
              <dd class="font-medium num-tabular text-[var(--md-sys-color-on-surface)] text-right">{{ userProfile.grade ? t('program.gradeSuffix', { grade: String(userProfile.grade).trim().replace(/(?:\s*级)+$/, '') }) : '—' }}</dd>
            </div>
            <div class="flex items-center justify-between gap-4 py-3">
              <dt class="text-[var(--app-color-on-surface-muted)]">{{ t('profile.direction') }}</dt>
              <dd class="font-medium text-[var(--md-sys-color-on-surface)] text-right">{{ userProfile.direction || t('profile.defaultDirection') }}</dd>
            </div>
            <div class="flex items-center justify-between gap-4 py-3">
              <dt class="text-[var(--app-color-on-surface-muted)]">{{ t('profile.enrollmentStatus') }}</dt>
              <dd class="font-medium text-[var(--md-sys-color-on-surface)] text-right">{{ status || t('profile.notRecorded') }}</dd>
            </div>
          </dl>
        </UiCard>

        <!-- Sensitive Privacy Fields -->
        <UiCard :title="t('profile.contactCardTitle')">
          <dl class="divide-y divide-[var(--app-color-outline-hairline)] text-[13px] -my-1">
            <div class="flex items-center justify-between gap-4 py-3">
              <dt class="text-[var(--app-color-on-surface-muted)] shrink-0">{{ t('profile.idCard') }}</dt>
              <dd class="font-mono num-tabular text-[var(--md-sys-color-on-surface)] text-right">
                {{ formatIdCard(userProfile.idCard) }}
              </dd>
            </div>
            <div class="flex items-center justify-between gap-4 py-3">
              <dt class="text-[var(--app-color-on-surface-muted)] shrink-0">{{ t('profile.email') }}</dt>
              <dd class="text-[var(--md-sys-color-on-surface)] text-right truncate">
                {{ formatEmail(userProfile.email) }}
              </dd>
            </div>
            <div class="flex items-center justify-between gap-4 py-3">
              <dt class="text-[var(--app-color-on-surface-muted)] shrink-0">{{ t('profile.phone') }}</dt>
              <dd class="font-mono num-tabular text-[var(--md-sys-color-on-surface)] text-right">
                {{ formatPhone(userProfile.phone) }}
              </dd>
            </div>
            <div class="flex items-center justify-between gap-4 py-3">
              <dt class="text-[var(--app-color-on-surface-muted)] shrink-0">{{ t('profile.address') }}</dt>
              <dd class="text-[var(--md-sys-color-on-surface)] text-right max-w-xs truncate">
                {{ formatAddress(userProfile.address) }}
              </dd>
            </div>
          </dl>
        </UiCard>
      </div>

      <!-- Status Changes History (学籍异动记录) -->
      <UiCard :title="t('profile.changesCardTitle')">
        <div v-if="!userProfile.changes || userProfile.changes.length === 0" class="text-center py-8 text-[13px] text-[var(--app-color-on-surface-muted)]">
          {{ t('profile.noChanges') }}
        </div>
        <div v-else class="space-y-4">
          <div
            v-for="(ch, idx) in userProfile.changes"
            :key="idx"
            class="flex items-start gap-3.5 text-[13px]"
          >
            <div class="w-2 h-2 rounded-full bg-[var(--md-sys-color-primary)] mt-1.5 shrink-0" />
            <div class="flex-1 min-w-0">
              <div class="flex items-center gap-2.5 flex-wrap">
                <span class="font-semibold text-[var(--md-sys-color-on-surface)] text-[14px]">{{ ch.type }}</span>
                <span class="text-[var(--app-color-on-surface-muted)] font-mono num-tabular text-[13px]">{{ ch.date }}</span>
              </div>
              <div class="text-[var(--md-sys-color-on-surface-variant)] mt-0.5 leading-relaxed">
                {{ ch.reason }} <span v-if="ch.remark">({{ ch.remark }})</span>
              </div>
            </div>
          </div>
        </div>
      </UiCard>
    </template>
  </div>
</template>

<script setup>
import { ref, computed } from 'vue';
import { verifiedProfileStatus } from '@/utils/profileStatus.js';
import UiCard from '@/components/ui/UiCard.vue';
import UiBentoCard from '@/components/ui/UiBentoCard.vue';
import UiOrganicIcon from '@/components/ui/UiOrganicIcon.vue';
import UiButton from '@/components/ui/UiButton.vue';
import UiBadge from '@/components/ui/UiBadge.vue';
import Icon from '@/components/icons/Icon.vue';
import { useSession } from '@/composables/useSession.js';
import { useToast } from '@/composables/useToast.js';
import { useI18n } from '@/composables/useI18n.js';

const { t } = useI18n();

const { isLoggedIn, userProfile, studentNumber, openLoginModal, refreshPersonalProfile } = useSession();
const { showToast } = useToast();
const status = computed(() => verifiedProfileStatus(userProfile));

const isMasked = ref(true);
const loading = ref(false);

function formatIdCard(card) {
  if (!card) return t('profile.notRegistered');
  if (!isMasked.value) return card;
  if (card.length >= 8) {
    return card.slice(0, 6) + '********' + card.slice(-4);
  }
  return '******';
}

function formatEmail(mail) {
  if (!mail) return t('profile.notRegistered');
  if (!isMasked.value) return mail;
  const parts = mail.split('@');
  if (parts.length === 2) {
    return parts[0].slice(0, 2) + '***@' + parts[1];
  }
  return '***@hrbust.edu.cn';
}

function formatPhone(phone) {
  if (!phone) return t('profile.notRegistered');
  if (!isMasked.value) return phone;
  if (phone.length >= 7) {
    return phone.slice(0, 3) + '****' + phone.slice(-4);
  }
  return '138****0000';
}

function formatAddress(addr) {
  if (!addr) return t('profile.notRegistered');
  if (!isMasked.value) return addr;
  return addr.slice(0, 8) + '***';
}

async function refreshProfile() {
  loading.value = true;
  try {
    await refreshPersonalProfile();
    showToast({ title: t('profile.syncSuccess'), type: 'success' });
  } catch (err) {
    showToast({ title: t('profile.syncFailed'), message: err.message, type: 'danger' });
  } finally {
    loading.value = false;
  }
}
</script>
