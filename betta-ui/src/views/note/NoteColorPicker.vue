<template>
  <el-popover v-model="visible" trigger="click" placement="bottom-end" :disabled="disabled" @after-enter="focusSelected">
    <div ref="palette" class="note-palette" role="group" aria-label="笔记颜色" @keydown.esc.stop="close">
      <button
        v-for="(option, key) in colors"
        :key="key"
        class="color-option"
        type="button"
        :style="{ backgroundColor: option.hex }"
        :title="option.label"
        :aria-label="option.label"
        :aria-pressed="key === value"
        @click="choose(key)"
      >
        <span v-if="key === value" class="el-icon-check" aria-hidden="true"></span>
      </button>
    </div>
    <button
      slot="reference"
      ref="trigger"
      type="button"
      class="color-trigger"
      :disabled="disabled"
      :aria-expanded="String(visible)"
      :title="label"
      :aria-label="label"
      @keydown.down.prevent="visible = true"
    >
      <span :style="{ backgroundColor: colors[value].hex }"></span>
    </button>
  </el-popover>
</template>

<script>
import { DEFAULT_NOTE_COLOR, NOTE_COLORS } from './noteColors'

// 每个入口只提交所选颜色，是否已持久化由笔记页面统一处理。
export default {
  name: 'NoteColorPicker',
  props: {
    value: { type: String, default: DEFAULT_NOTE_COLOR },
    label: { type: String, required: true },
    disabled: Boolean
  },
  data() {
    return { colors: NOTE_COLORS, visible: false }
  },
  methods: {
    choose(color) {
      this.close()
      this.$emit('change', color)
    },
    close() {
      this.visible = false
      this.$refs.trigger.focus()
    },
    focusSelected() {
      this.$refs.palette.querySelector('[aria-pressed="true"]').focus()
    }
  }
}
</script>

<style scoped>
.note-palette {
  display: flex;
  gap: 6px;
}

.color-option,
.color-trigger {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border: 0;
  padding: 0;
  cursor: pointer;
}

.color-option {
  width: 26px;
  height: 26px;
  border-radius: 50%;
  color: #303133;
  font-weight: bold;
}

.color-trigger {
  width: 28px;
  height: 28px;
  border-radius: 5px;
  background: transparent;
}

.color-trigger span {
  width: 14px;
  height: 14px;
  border: 1px solid rgba(48, 49, 51, .14);
  border-radius: 50%;
}

.color-trigger:hover {
  background: rgba(48, 49, 51, .05);
}

.color-option:focus-visible,
.color-trigger:focus-visible {
  outline: 2px solid #397d88;
  outline-offset: 1px;
}

.color-trigger:disabled {
  cursor: wait;
}
</style>
