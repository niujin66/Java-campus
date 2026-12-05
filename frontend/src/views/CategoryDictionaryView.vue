<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { getCategoryDictionary, hideCategory, saveCategory, type Category } from '../api/creditModeration'

const categories = ref<Category[]>([])
const form = ref<{ id?: number; name: string; parentId: number; sortNo: number }>()
const hiding = ref<Category>()
const busy = ref(false)
const error = ref('')
const message = ref('')

function edit(category?: Category) {
  error.value = ''
  message.value = ''
  hiding.value = undefined
  form.value = {
    id: category?.id, name: category?.name ?? '', parentId: category?.parentId ?? 0, sortNo: category?.sortNo ?? 0,
  }
}

async function perform(update?: () => Promise<unknown>, success = '') {
  if (busy.value) return
  busy.value = true
  error.value = ''
  message.value = ''
  try {
    if (update) {
      await update()
      form.value = undefined
      hiding.value = undefined
      message.value = success
    }
    categories.value = (await getCategoryDictionary()).categories
  } catch (failure) {
    error.value = (failure as Error).message
  } finally {
    busy.value = false
  }
}

function save() {
  if (!form.value || !form.value.name.trim()) return
  const edit = { ...form.value, name: form.value.name.trim() }
  return perform(() => saveCategory(edit), '分类已保存并启用。')
}

function hide() {
  if (!hiding.value) return
  const id = hiding.value.id
  return perform(() => hideCategory(id), '分类已隐藏。')
}

onMounted(() => perform())
</script>

<template>
  <div class="container-wide identity-review governance">
    <section class="auth-panel">
      <div class="auth-panel-heading"><h1>物品分类</h1><button class="auth-primary" type="button" :disabled="busy" @click="edit()">新增分类</button></div>
      <p v-if="busy" role="status">正在读取或保存分类…</p>
      <p v-if="error" class="auth-error" role="alert">{{ error }}</p>
      <p v-if="message" role="status">{{ message }}</p>
      <form v-if="form" class="governance-form" @submit.prevent="save">
        <label for="category-name">分类名称</label>
        <input id="category-name" v-model="form.name" required maxlength="50" />
        <label for="category-parent">上级分类</label>
        <select id="category-parent" v-model="form.parentId">
          <option :value="0">一级分类</option>
          <option v-for="category in categories.filter(row => row.isShow && row.id !== form?.id)" :key="category.id" :value="category.id">{{ category.name }} #{{ category.id }}</option>
        </select>
        <label for="category-sort">排序号</label>
        <input id="category-sort" v-model.number="form.sortNo" type="number" required min="0" max="2147483647" />
        <div class="auth-inline"><button class="auth-primary" :disabled="busy">保存并启用</button><button class="auth-secondary" type="button" :disabled="busy" @click="form = undefined">取消</button></div>
      </form>
      <form v-if="hiding" class="governance-form" @submit.prevent="hide">
        <p>隐藏「{{ hiding.name }}」后，新发布时将无法选择它及其下级分类。</p>
        <div class="auth-inline"><button class="auth-primary" :disabled="busy">确认隐藏</button><button class="auth-secondary" type="button" :disabled="busy" @click="hiding = undefined">取消</button></div>
      </form>
      <ul class="governance-list">
        <li v-for="category in categories" :key="category.id">
          <div class="auth-panel-heading">
            <div><strong>{{ category.name }}</strong><p>#{{ category.id }} · {{ category.parentId ? categories.find(row => row.id === category.parentId)?.name ?? '上级 #' + category.parentId : '一级分类' }} · {{ category.isShow ? '启用' : '已隐藏' }}</p></div>
            <div class="auth-inline">
              <button class="auth-secondary" type="button" :disabled="busy" @click="edit(category)">{{ category.isShow ? '编辑' : '编辑并启用' }}</button>
              <button v-if="category.isShow" class="auth-secondary" type="button" :disabled="busy" @click="hiding = category; form = undefined; message = ''; error = ''">隐藏 {{ category.name }}</button>
            </div>
          </div>
        </li>
      </ul>
    </section>
  </div>
</template>
