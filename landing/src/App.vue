<script setup>
import HeroSection from './components/HeroSection.vue'
import PlatformsSection from './components/PlatformsSection.vue'
import SiteFooter from './components/SiteFooter.vue'
import LanguageSwitch from './components/LanguageSwitch.vue'
</script>

<template>
  <div
    class="relative min-h-screen bg-ink-950 text-[#f0f2f5] selection:bg-brand-500/40 selection:text-white"
  >
    <div class="fixed right-5 top-5 z-50">
      <LanguageSwitch variant="dark" />
    </div>
    <main>
      <HeroSection />
      <PlatformsSection />
    </main>
    <SiteFooter />
  </div>
</template>
