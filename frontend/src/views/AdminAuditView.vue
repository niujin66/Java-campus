<script setup lang="ts">
import { useRoute } from 'vue-router'
import IdentityReviewView from './IdentityReviewView.vue'
import ItemAuditView from './ItemAuditView.vue'
import ReportModerationView from './ReportModerationView.vue'
import CategoryDictionaryView from './CategoryDictionaryView.vue'

const route = useRoute()
const tabs = [
  { key: '', label: '校园身份复核' },
  { key: 'items', label: '物品审核' },
  { key: 'reports', label: '举报与申诉' },
  { key: 'categories', label: '物品分类' },
]
</script>

<template>
  <div class="container-wide">
    <nav class="auth-inline audit-nav" aria-label="后台审核">
      <RouterLink v-for="tab in tabs" :key="tab.key"
                  :to="{ name: 'admin-audit', query: tab.key ? { tab: tab.key } : {} }"
                  custom v-slot="{ href, navigate }">
        <a :href="href" class="auth-secondary" :aria-current="(route.query.tab ?? '') === tab.key ? 'page' : undefined"
           @click="navigate">{{ tab.label }}</a>
      </RouterLink>
    </nav>
  </div>
  <ItemAuditView v-if="route.query.tab === 'items'" />
  <ReportModerationView v-else-if="route.query.tab === 'reports'" />
  <CategoryDictionaryView v-else-if="route.query.tab === 'categories'" />
  <IdentityReviewView v-else />
</template>

<style scoped>
.audit-nav { padding-top: 1.5rem; flex-wrap: wrap; }
.audit-nav [aria-current="page"] { border-color: var(--brand); color: var(--brand); }
</style>
