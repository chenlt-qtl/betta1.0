<template>
  <div
    ref="notePage"
    class="app-container note-page"
    :class="{ 'is-sidebar-resizing': sidebarResizing }"
    :style="{ '--note-sidebar-width': sidebarWidth + 'px' }"
  >
    <nav ref="noteRail" class="note-rail">
      <el-tooltip content="文件" placement="right">
        <i class="el-icon-folder-opened" :class="{ active: activePanel === 'files' }" @click="switchPanel('files')"></i>
      </el-tooltip>
      <el-tooltip content="搜索" placement="right">
        <i class="el-icon-search" :class="{ active: activePanel === 'search' }" @click="switchPanel('search')"></i>
      </el-tooltip>
      <el-tooltip content="收藏" placement="right">
        <i class="el-icon-collection-tag" :class="{ active: activePanel === 'favorites' }" @click="switchPanel('favorites')"></i>
      </el-tooltip>
      <el-tooltip content="打开/创建今天的日记" placement="right">
        <i
          :class="journalOpening ? 'el-icon-loading' : 'el-icon-date'"
          @click="handleOpenJournal"
          v-hasPermi="['system:note:add']"
        ></i>
      </el-tooltip>
      <el-tooltip content="日记设置" placement="right">
        <i class="el-icon-setting" @click="openJournalSettings" v-hasPermi="['system:note:list']"></i>
      </el-tooltip>
      <div v-if="favoriteShortcuts.length" class="favorite-rail" role="group" aria-label="收藏笔记快捷打开">
        <div class="favorite-shortcuts">
          <el-tooltip
            v-for="item in favoriteShortcuts"
            :key="item.path"
            :content="item.path"
            placement="right"
            transition=""
            manual
            :value="favoriteTooltipPath === item.path"
          >
            <button
              class="favorite-shortcut"
              type="button"
              :aria-label="'打开笔记 ' + item.path"
              :aria-current="item.path === currentPath ? 'page' : null"
              :style="{ backgroundColor: item.background }"
              @mouseenter="favoriteTooltipPath = item.path"
              @mouseleave="hideFavoriteTooltip(item.path)"
              @focus="favoriteTooltipPath = item.path"
              @blur="hideFavoriteTooltip(item.path)"
              @click="openNote(item.path)"
            >
              <span v-if="item.label" class="favorite-shortcut-label">{{ item.label }}</span>
              <span v-else class="el-icon-document" aria-hidden="true"></span>
              <span v-if="item.path === currentPath" class="el-icon-check" aria-hidden="true"></span>
            </button>
          </el-tooltip>
        </div>
      </div>
      <el-tooltip :content="sidebarCollapsed ? '展开侧栏' : '收起侧栏'" placement="right">
        <i
          class="sidebar-toggle"
          :class="sidebarCollapsed ? 'el-icon-s-unfold' : 'el-icon-s-fold'"
          @click="toggleSidebar"
        ></i>
      </el-tooltip>
    </nav>

    <aside v-show="!sidebarCollapsed" class="note-sidebar">
      <div v-if="activePanel === 'search'" class="sidebar-toolbar">
        <el-input
          ref="searchInput"
          v-model="keyword"
          size="small"
          clearable
          prefix-icon="el-icon-search"
          placeholder="输入并开始搜索..."
          @input="queueSearch"
          @keyup.enter.native="handleSearch"
          @clear="clearSearch"
        />
      </div>
      <div v-if="activePanel === 'files'" class="sidebar-actions">
        <el-popover
          v-model="folderDropdownVisible"
          placement="bottom-start"
          width="260"
          trigger="click"
          popper-class="note-folder-popover"
        >
          <el-tree
            class="folder-filter-tree"
            node-key="path"
            :data="folderTreeData"
            :props="treeProps"
            :expand-on-click-node="false"
            default-expand-all
            @node-click="handleFolderFilterClick"
          >
            <span slot-scope="{ node, data }" class="tree-node" :class="{ active: data.path === selectedFolderPath }">
              <i :class="data.path ? 'el-icon-folder' : 'el-icon-folder-opened'"></i>
              <span class="tree-label">{{ node.label }}</span>
            </span>
          </el-tree>
          <el-button slot="reference" class="folder-filter-btn" size="mini" icon="el-icon-folder-opened">
            {{ selectedFolderName }}
            <i class="el-icon-arrow-down el-icon--right"></i>
          </el-button>
        </el-popover>
        <el-dropdown trigger="click" @command="handleCreate" v-hasPermi="['system:note:add']">
          <el-button size="mini" icon="el-icon-plus" type="primary" plain>
            <i class="el-icon-arrow-down el-icon--right"></i>
          </el-button>
          <el-dropdown-menu slot="dropdown">
            <el-dropdown-item command="file">文件</el-dropdown-item>
            <el-dropdown-item command="directory">文件夹</el-dropdown-item>
          </el-dropdown-menu>
        </el-dropdown>
        <el-tooltip content="移动已勾选项目" placement="top">
          <span>
            <el-button
              size="mini"
              icon="el-icon-rank"
              :disabled="!moveSelection.length || moveSubmitting"
              @click="openMoveDialog"
              v-hasPermi="['system:note:edit']"
            ></el-button>
          </span>
        </el-tooltip>
      </div>
      <div class="sidebar-body">
        <el-tree
          v-if="activePanel === 'files'"
          ref="tree"
          class="note-tree"
          node-key="path"
          :data="visibleTreeData"
          :props="treeProps"
          :expand-on-click-node="false"
          show-checkbox
          check-strictly
          @check-change="handleMoveCheckChange"
          @node-click="handleNodeClick"
        >
          <span slot-scope="{ node, data }" class="tree-node" :class="{ active: data.path === currentPath }">
            <i :class="data.type === 'directory' ? 'el-icon-folder' : 'el-icon-document'"></i>
            <span class="tree-label">{{ node.label }}</span>
          </span>
        </el-tree>
        <div v-else-if="activePanel === 'search'" class="search-results">
          <div v-if="searchLoading" class="search-empty">搜索中...</div>
          <template v-else>
            <div
              v-for="item in searchResults"
              :key="item.path"
              class="search-item"
              @click="openNote(item.path)"
            >
              <div class="search-title">{{ item.name }}</div>
              <div class="search-path">{{ item.path }}</div>
              <div class="search-snippet">{{ item.snippet }}</div>
            </div>
          </template>
          <div v-if="!searchLoading && !searchResults.length" class="search-empty">
            {{ keyword ? '未找到匹配结果。' : '输入关键词后开始搜索。' }}
          </div>
        </div>
        <div v-else class="favorite-results">
          <div v-if="favoriteLoading" class="favorite-empty">收藏加载中...</div>
          <template v-else>
            <div v-if="favoriteLoadError" class="favorite-empty">
              收藏加载失败，
              <el-button type="text" size="mini" @click="loadFavorites">重新加载</el-button>
            </div>
            <div
              v-for="item in favoriteShortcuts"
              :key="item.path"
              class="favorite-item"
            >
              <button type="button" class="favorite-open" @click="openNote(item.path)">
                <span class="favorite-title">{{ item.name }}</span>
                <span class="favorite-path">{{ item.path }}</span>
              </button>
              <note-color-picker
                v-hasPermi="['system:note:edit']"
                class="favorite-color-picker"
                :value="item.color"
                :disabled="item.saving"
                :label="'设置笔记颜色 ' + item.path"
                @change="setNoteColor(item.path, $event)"
              />
            </div>
            <div v-if="!favoriteLoadError && !favoriteNotes.length" class="favorite-empty">暂无收藏笔记。</div>
          </template>
        </div>
      </div>
    </aside>

    <div
      v-show="!sidebarCollapsed"
      class="sidebar-resizer"
      role="separator"
      aria-orientation="vertical"
      @mousedown.prevent="startSidebarResize"
    ></div>

    <main class="note-workspace">
      <div v-if="openNotes.length" class="note-tabs">
        <div
          v-for="note in openNotes"
          :key="note.id"
          class="note-tab"
          :class="{ active: note.id === activeNoteId }"
          :title="note.path"
          @click="activateNoteTab(note.id)"
        >
          <i class="el-icon-document"></i>
          <span class="note-tab-title">{{ note.title }}</span>
          <span v-if="note.dirty" class="note-tab-dirty"></span>
          <i class="el-icon-close note-tab-close" @click.stop="requestCloseNoteTab(note.id)"></i>
        </div>
      </div>
      <div class="workspace-topbar">
        <div class="workspace-nav">
          <el-button type="text" icon="el-icon-back" />
          <el-button type="text" icon="el-icon-right" />
        </div>
        <el-input
          v-model="title"
          class="workspace-title-input"
          size="mini"
          :disabled="!currentPath"
          @input="incrementNoteContextVersion"
          @blur="handleTitleBlur"
        />
        <div class="workspace-actions">
          <el-tag v-if="currentPath" size="mini" :type="dirty ? 'warning' : 'success'">
            {{ dirty ? '未保存' : '已保存' }}
          </el-tag>
          <el-button-group>
            <el-button size="mini" icon="el-icon-edit" :type="viewer ? '' : 'primary'" @click="viewer = false"></el-button>
            <el-button size="mini" icon="el-icon-view" :type="viewer ? 'primary' : ''" @click="viewer = true"></el-button>
          </el-button-group>
          <el-tooltip :content="tocCollapsed ? '展开目录' : '收起目录'" placement="bottom">
            <el-button
              size="mini"
              :icon="tocCollapsed ? 'el-icon-s-unfold' : 'el-icon-s-fold'"
              :disabled="!currentPath || currentNodeType !== 'file' || !viewer"
              @click="tocCollapsed = !tocCollapsed"
            ></el-button>
          </el-tooltip>
          <el-tooltip :content="currentFavorite ? '取消收藏' : '收藏笔记'" placement="bottom">
            <span>
              <el-button
                class="favorite-button"
                :class="{ 'is-favorite': currentFavorite }"
                size="mini"
                :icon="'el-icon-star-off'"
                :disabled="!currentPath || currentNodeType !== 'file' || favoriteUpdating"
                @click="handleFavorite"
                v-hasPermi="['system:note:edit']"
              ></el-button>
            </span>
          </el-tooltip>
          <note-color-picker
            v-if="currentNodeType === 'file' && noteColors[currentPath]"
            :key="currentPath"
            v-hasPermi="['system:note:edit']"
            :value="noteColors[currentPath].color"
            :disabled="noteColors[currentPath].saving"
            :label="'设置笔记颜色 ' + currentPath"
            @change="setNoteColor(currentPath, $event)"
          />
          <el-button size="mini" icon="el-icon-check" type="primary" :disabled="!currentPath || currentNodeType !== 'file' || !dirty" @click="save" v-hasPermi="['system:note:edit']">保存</el-button>
          <el-button size="mini" icon="el-icon-download" :disabled="!currentPath || currentNodeType !== 'file'" @click="handleDownload" v-hasPermi="['system:note:download']"></el-button>
          <el-button size="mini" icon="el-icon-delete" type="danger" plain :disabled="!currentPath" @click="handleDelete" v-hasPermi="['system:note:remove']"></el-button>
        </div>
      </div>

      <div class="note-toolbar">
        <div class="title-input path-title">{{ currentPath}}</div>
      </div>

      <div class="note-canvas">
        <div v-if="currentPath && currentNodeType === 'file'" class="editor-wrap">
          <note-markdown
            :key="activeNoteId"
            v-model="content"
            :viewer="viewer"
            :note-path="currentPath"
            :resource-base="resourceBase"
            :toc-collapsed="tocCollapsed"
            @change="markDirty"
            @blur="handleEditorBlur"
          />
        </div>
        <div v-else-if="currentPath && currentNodeType === 'directory'" class="note-folder-empty">
          <i class="el-icon-folder"></i>
          <div class="folder-name">{{ title }}</div>
        </div>
        <el-empty v-else class="note-empty" description="选择或新建一篇笔记" />
      </div>
    </main>

    <el-dialog
      title="移动到"
      :visible.sync="moveDialogVisible"
      width="500px"
      append-to-body
      :close-on-click-modal="false"
      @closed="resetMoveTarget"
    >
      <div class="move-summary">
        已选择 {{ moveSelection.length }} 个{{ moveSelectionType === 'directory' ? '文件夹' : '文件' }}
      </div>
      <el-tree
        class="move-folder-tree"
        node-key="path"
        :data="moveFolderTreeData"
        :props="treeProps"
        :expand-on-click-node="false"
        default-expand-all
        @node-click="handleMoveTargetClick"
      >
        <span
          slot-scope="{ node, data }"
          class="tree-node"
          :class="{ active: moveTargetSelected && data.path === moveTargetDirectory, disabled: data.disabled }"
        >
          <i :class="data.path ? 'el-icon-folder' : 'el-icon-folder-opened'"></i>
          <span class="tree-label">{{ node.label }}</span>
        </span>
      </el-tree>
      <span slot="footer" class="dialog-footer">
        <el-button @click="moveDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="moveSubmitting" @click="submitMove">确定移动</el-button>
      </span>
    </el-dialog>

    <el-dialog
      title="日记设置"
      :visible.sync="journalSettingsVisible"
      width="500px"
      append-to-body
      :close-on-click-modal="false"
    >
      <div class="journal-settings-label">日记的存放位置</div>
      <div class="journal-settings-help">选择每天日记笔记的保存目录，默认保存到根目录。</div>
      <el-tree
        ref="journalFolderTree"
        class="journal-folder-tree"
        node-key="path"
        :data="journalFolderTreeData"
        :props="treeProps"
        :expand-on-click-node="false"
        :current-node-key="journalDirectory"
        highlight-current
        default-expand-all
        @node-click="handleJournalDirectoryClick"
      >
        <span slot-scope="{ node, data }" class="tree-node" :class="{ active: data.path === journalDirectory }">
          <i :class="data.path ? 'el-icon-folder' : 'el-icon-folder-opened'"></i>
          <span class="tree-label">{{ node.label }}</span>
        </span>
      </el-tree>
      <span slot="footer" class="dialog-footer">
        <el-button @click="journalSettingsVisible = false">取消</el-button>
        <el-button
          type="primary"
          :loading="journalSettingsSaving"
          @click="saveJournalSettings"
          v-hasPermi="['system:note:edit']"
        >保存</el-button>
      </span>
    </el-dialog>
  </div>
</template>

<script>
import { saveAs } from 'file-saver'
import NoteMarkdown from '@/components/NoteMarkdown'
import NoteColorPicker from './NoteColorPicker'
import { DEFAULT_NOTE_COLOR, NOTE_COLORS } from './noteColors'
import {
  createNoteFile,
  deleteNoteFile,
  downloadNoteFile,
  getFavoriteNotes,
  getJournalSettings,
  getNoteContent,
  getNoteTree,
  moveNoteFiles,
  openTodayJournal,
  renameNoteFile,
  saveNoteContent,
  searchNotes,
  updateJournalSettings,
  updateNoteColor,
  updateNoteFavorite
} from '@/api/note'

function isNoteColor(color) {
  return typeof color === 'string' && Object.prototype.hasOwnProperty.call(NOTE_COLORS, color)
}

export default {
  name: 'NoteIndex',
  components: { NoteMarkdown, NoteColorPicker },
  data() {
    return {
      // 左侧搜索关键词；搜索面板输入时会做防抖请求。
      keyword: '',
      // 左侧工具栏当前激活的面板：files 文件树、search 搜索结果、favorites 收藏列表。
      activePanel: 'files',
      // 折叠时仅隐藏侧栏，保留 48px 工具栏和侧栏内的业务状态。
      sidebarCollapsed: false,
      // 侧栏宽度仅在当前页面会话中生效，刷新后恢复默认值。
      sidebarWidth: 360,
      sidebarResizing: false,
      sidebarResizeStartX: 0,
      sidebarResizeStartWidth: 360,
      previousBodyCursor: '',
      previousBodyUserSelect: '',
      searchResults: [],
      // 搜索 loading 与请求序号配合使用，避免慢请求覆盖后输入的新结果。
      searchLoading: false,
      searchTimer: null,
      searchSeq: 0,
      // 收藏列表是当前笔记收藏状态的唯一数据源，接口失败时不提前修改本地状态。
      favoriteNotes: [],
      // 直接控制提示显隐，避免快速移入相邻圆签时旧提示延迟关闭。
      favoriteTooltipPath: '',
      favoriteLoading: false,
      favoriteLoadError: false,
      favoriteLoadSeq: 0,
      favoriteUpdating: false,
      // 收藏圆签、列表和页签共用每篇笔记的颜色；请求序号防止迟到的读取覆盖刚保存的颜色。
      noteColors: Object.create(null),
      colorRequestSeq: 0,
      // 日记创建和设置分别加锁，防止连续点击产生重复请求或旧设置覆盖新选择。
      journalOpening: false,
      journalSettingsVisible: false,
      journalSettingsLoading: false,
      journalSettingsSaving: false,
      journalDirectory: '',
      // 后端返回的 Markdown vault 文件树，仅展示笔记和普通目录，图片附件目录在后端已隐藏。
      treeData: [],
      treeProps: {
        children: 'children',
        label: 'name'
      },
      // 文件夹筛选只影响左侧主树展示；空路径代表 vault 根目录。
      selectedFolderPath: '',
      folderDropdownVisible: false,
      // 移动选择与普通节点点击相互独立；文件可多选，文件夹只能单选且不能与文件混选。
      moveSelection: [],
      syncingMoveChecks: false,
      moveDialogVisible: false,
      moveTargetDirectory: '',
      moveTargetSelected: false,
      moveSubmitting: false,
      // 每个已打开页签独立保存正文、版本和显示状态，切换时不会覆盖其他笔记的编辑上下文。
      openNotes: [],
      activeNoteId: '',
      nextNoteTabId: 1,
      noteOpenSeq: 0,
      openingNotePaths: {},
      // 当前选中的 vault 相对路径和节点类型；文件夹选中时会清空正文区域。
      currentPath: '',
      currentNodeType: '',
      // 单调版本用于识别导航、正文和标题发生过 A→B→A，避免迟到的日记响应覆盖新上下文。
      noteContextVersion: 0,
      // 顶部标题输入框内容。文件失焦时会重命名文件，文件夹失焦时会重命名目录。
      title: '',
      // 当前笔记正文、服务端 hash 和资源访问前缀。hash 用于保存时做冲突检测。
      content: '',
      hash: '',
      resourceBase: '',
      // dirty 只代表正文是否有真实用户改动；初始化/切换笔记不会置为未保存。
      dirty: false,
      loadingNote: false,
      renamingTitle: false,
      // 目录状态由页面持有，按钮放在顶部工具栏；手机端默认收起以节省横向空间。
      tocCollapsed: this.isMobileViewport(),
      viewer: true
    }
  },
  created() {
    this.loadTree()
    // 初始化即加载收藏，用于推导默认打开笔记后的收藏按钮状态。
    this.loadFavorites()
  },
  computed: {
    folderTreeData() {
      // 下拉框只展示文件夹节点，并额外提供根目录入口用于恢复显示全部根级内容。
      return [{
        name: '全部笔记',
        path: '',
        type: 'directory',
        children: this.buildFolderTree(this.treeData)
      }]
    },
    visibleTreeData() {
      if (!this.selectedFolderPath) {
        return this.treeData
      }
      const selectedNode = this.findNodeByPath(this.treeData, this.selectedFolderPath)
      return selectedNode && selectedNode.children ? selectedNode.children : []
    },
    selectedFolderName() {
      if (!this.selectedFolderPath) {
        return '全部笔记'
      }
      const selectedNode = this.findNodeByPath(this.treeData, this.selectedFolderPath)
      return selectedNode ? selectedNode.name : '全部笔记'
    },
    moveSelectionType() {
      return this.moveSelection.length ? this.moveSelection[0].type : ''
    },
    moveFolderTreeData() {
      // 目标树只保留目录，并标记会造成原地移动或目录循环的非法目标。
      return [{
        name: '全部笔记（根目录）',
        path: '',
        type: 'directory',
        disabled: this.isInvalidMoveTarget(''),
        children: this.buildMoveFolderTree(this.treeData)
      }]
    },
    journalFolderTreeData() {
      // 日记只能保存到真实目录；空路径作为固定的 vault 根目录入口。
      return [{
        name: '根目录',
        path: '',
        type: 'directory',
        children: this.buildFolderTree(this.treeData)
      }]
    },
    currentFavorite() {
      return this.currentNodeType === 'file' && this.favoriteNotes.some(item => item.path === this.currentPath)
    },
    favoriteShortcuts() {
      return this.favoriteNotes.map(item => {
        const title = this.fileTitle(item.path)
        // 纯数字标题保留前导零，其他标题跳过开头的编号。
        const shortTitle = /^\p{Nd}+$/u.test(title) ? title : title.replace(/^[\p{Nd}.\s]+/u, '')
        const state = this.noteColors[item.path]
        const color = state ? state.color : DEFAULT_NOTE_COLOR
        return {
          name: item.name,
          path: item.path,
          label: Array.from(shortTitle).slice(0, 2).join(''),
          color,
          saving: !state || state.saving,
          background: NOTE_COLORS[color].hex
        }
      })
    }
  },
  mounted() {
    window.addEventListener('resize', this.handleResize)
  },
  beforeDestroy() {
    window.removeEventListener('resize', this.handleResize)
    window.clearTimeout(this.searchTimer)
    // 页面销毁时兜底移除拖拽监听和全局样式，避免影响其他页面。
    this.stopSidebarResize()
  },
  methods: {
    isMobileViewport() {
      return window.innerWidth <= 768
    },
    isCompactViewport() {
      return window.innerWidth <= 960
    },
    handleResize() {
      if (this.isMobileViewport()) {
        this.tocCollapsed = true
      }
      if (this.isCompactViewport()) {
        // 切换为上下布局时立即停止拖拽，移动端侧栏宽度继续由媒体查询控制。
        this.stopSidebarResize()
        return
      }
      this.sidebarWidth = this.clampSidebarWidth(this.sidebarWidth)
    },
    getSidebarWidthBounds() {
      const pageWidth = this.$refs.notePage ? this.$refs.notePage.clientWidth : window.innerWidth
      const railWidth = this.$refs.noteRail ? this.$refs.noteRail.offsetWidth : 48
      // 最大宽度同时受固定上限和页面可用宽度 55% 限制，确保右侧工作区仍有可用空间。
      const availableWidth = Math.max(0, pageWidth - railWidth)
      return {
        min: 240,
        max: Math.max(240, Math.min(600, Math.floor(availableWidth * 0.55)))
      }
    },
    clampSidebarWidth(width) {
      const bounds = this.getSidebarWidthBounds()
      return Math.min(bounds.max, Math.max(bounds.min, width))
    },
    startSidebarResize(event) {
      if (this.isCompactViewport() || event.button !== 0 || this.sidebarResizing) {
        return
      }
      this.sidebarResizing = true
      this.sidebarResizeStartX = event.clientX
      this.sidebarResizeStartWidth = this.sidebarWidth
      this.previousBodyCursor = document.body.style.cursor
      this.previousBodyUserSelect = document.body.style.userSelect
      // 拖动超出页面区域后仍保持调整光标，并避免误选树节点或正文文字。
      document.body.style.cursor = 'col-resize'
      document.body.style.userSelect = 'none'
      window.addEventListener('mousemove', this.handleSidebarResize)
      window.addEventListener('mouseup', this.stopSidebarResize)
      window.addEventListener('blur', this.stopSidebarResize)
    },
    handleSidebarResize(event) {
      if (!this.sidebarResizing) {
        return
      }
      const nextWidth = this.sidebarResizeStartWidth + event.clientX - this.sidebarResizeStartX
      this.sidebarWidth = this.clampSidebarWidth(nextWidth)
    },
    stopSidebarResize() {
      window.removeEventListener('mousemove', this.handleSidebarResize)
      window.removeEventListener('mouseup', this.stopSidebarResize)
      window.removeEventListener('blur', this.stopSidebarResize)
      if (!this.sidebarResizing) {
        return
      }
      this.sidebarResizing = false
      document.body.style.cursor = this.previousBodyCursor
      document.body.style.userSelect = this.previousBodyUserSelect
    },
    loadTree() {
      return getNoteTree().then(res => {
        this.treeData = res.data || []
        this.ensureSelectedFolderExists()
        this.syncMoveSelectionWithTree()
      })
    },
    hideFavoriteTooltip(path) {
      // 上一个按钮失焦时，鼠标可能已移到另一篇笔记。
      if (this.favoriteTooltipPath === path) this.favoriteTooltipPath = ''
    },
    loadFavorites() {
      // 仅允许最后发起的请求落地，避免旧响应覆盖收藏操作、重命名或删除后的新状态。
      const seq = ++this.favoriteLoadSeq
      const colorSeq = ++this.colorRequestSeq
      this.favoriteLoading = true
      this.favoriteLoadError = false
      return getFavoriteNotes().then(res => {
        if (seq !== this.favoriteLoadSeq) {
          // 旧请求已被更新请求接管，不再参与当前页面状态和失败提示。
          return true
        }
        this.favoriteNotes = res.data || []
        this.favoriteNotes.forEach(note => this.readNoteColor(note, colorSeq))
        this.pruneNoteColors()
        return true
      }).catch(() => {
        // 加载失败时保留已有列表；错误状态只由最新请求维护，旧请求失败不干扰当前视图。
        if (seq !== this.favoriteLoadSeq) {
          return true
        }
        this.favoriteLoadError = true
        // 收藏加载已转换为页面错误态，返回明确标记避免 fire-and-forget 调用产生未处理拒绝。
        return false
      }).finally(() => {
        if (seq === this.favoriteLoadSeq) {
          this.favoriteLoading = false
        }
      })
    },
    readNoteColor(note, seq) {
      if (!note || !note.path) return
      const state = this.noteColors[note.path]
      const color = isNoteColor(note.color) ? note.color : DEFAULT_NOTE_COLOR
      if (!state) {
        this.$set(this.noteColors, note.path, { color, seq, saving: false })
      } else if (seq > state.seq) {
        state.color = color
        state.seq = seq
      }
    },
    setNoteColor(path, color) {
      const state = this.noteColors[path]
      if (!state || state.saving || !isNoteColor(color)) return
      state.saving = true
      return updateNoteColor({ path, color }).then(({ data }) => {
        if (!data || !isNoteColor(data.color)) {
          this.$modal.msgWarning('未能确认笔记颜色，请重试')
          return
        }
        // 即使切走页签或移动了文件，也只更新发起操作的笔记，不回填正文或草稿版本。
        state.color = data.color
        state.seq = ++this.colorRequestSeq
      }).catch(() => {
        // 请求层已显示服务端错误；保留原色，以便重试。
      }).finally(() => {
        state.saving = false
        this.pruneNoteColors()
      })
    },
    pruneNoteColors() {
      // 打开或选色请求结束前保留状态，避免重开同一笔记时丢失正在保存的颜色。
      const retained = new Set(this.favoriteNotes.map(note => note.path))
      this.openNotes.forEach(note => retained.add(note.path))
      Object.keys(this.noteColors).forEach(path => {
        if (!retained.has(path) && !this.openingNotePaths[path] && !this.noteColors[path].saving) {
          this.$delete(this.noteColors, path)
        }
      })
    },
    updateNotePathReferences(source, type, target) {
      // 文件操作已成功，先同步本地快捷入口，避免列表刷新失败时仍指向旧路径。
      if (target) {
        this.favoriteNotes = this.favoriteNotes.map(note => {
          const path = this.replaceMovedPath(note.path, source, type, target)
          return path === note.path ? note : { ...note, path, name: this.basename(path) }
        })
      } else {
        this.favoriteNotes = this.favoriteNotes.filter(note => !this.isSameOrDescendantPath(note.path, source, type))
      }
      // 在途读取随文件迁移，删除时直接失效，避免旧响应重新打开原路径。
      Object.keys(this.openingNotePaths).forEach(path => {
        if (!this.isSameOrDescendantPath(path, source, type)) return
        const request = this.openingNotePaths[path]
        this.$delete(this.openingNotePaths, path)
        if (target) {
          request.path = this.replaceMovedPath(path, source, type, target)
          this.$set(this.openingNotePaths, request.path, request)
        }
      })
      Object.keys(this.noteColors).forEach(path => {
        if (this.isSameOrDescendantPath(path, source, type)) {
          if (target) {
            this.$set(this.noteColors, this.replaceMovedPath(path, source, type, target), this.noteColors[path])
          }
          this.$delete(this.noteColors, path)
        }
      })
    },
    buildFolderTree(nodes) {
      // 主树里同时有文件和文件夹；下拉筛选树只保留文件夹，避免用户选中文件后语义不清。
      return (nodes || []).filter(item => item.type === 'directory').map(item => ({
        ...item,
        children: this.buildFolderTree(item.children || [])
      }))
    },
    buildMoveFolderTree(nodes) {
      return (nodes || []).filter(item => item.type === 'directory').map(item => ({
        ...item,
        disabled: this.isInvalidMoveTarget(item.path),
        children: this.buildMoveFolderTree(item.children || [])
      }))
    },
    findNodeByPath(nodes, path) {
      for (const item of nodes || []) {
        if (item.path === path) {
          return item
        }
        const child = this.findNodeByPath(item.children || [], path)
        if (child) {
          return child
        }
      }
      return null
    },
    ensureSelectedFolderExists() {
      // 目录被删除或重命名后，筛选路径会失效；此时回到根目录，避免主树长期显示空白。
      if (this.selectedFolderPath && !this.findNodeByPath(this.treeData, this.selectedFolderPath)) {
        this.selectedFolderPath = ''
      }
    },
    handleFolderFilterClick(data) {
      const nextPath = data.path || ''
      // 筛选仅改变左侧文件树范围，已打开页签及当前编辑上下文继续保留。
      this.clearMoveSelection()
      this.selectedFolderPath = nextPath
      this.folderDropdownVisible = false
    },
    clearCurrentSelection() {
      // 仅清空工作区当前对象；已打开页签由关闭、删除等各自流程维护。
      this.incrementNoteContextVersion()
      this.noteOpenSeq += 1
      this.activeNoteId = ''
      this.currentPath = ''
      this.currentNodeType = ''
      this.title = ''
      this.content = ''
      this.hash = ''
      this.resourceBase = ''
      this.dirty = false
      this.loadingNote = false
    },
    switchPanel(panel) {
      this.activePanel = panel
      if (panel === 'files') {
        // 切回文件树时清空搜索状态，避免下次进入搜索面板看到旧结果。
        this.clearSearch()
      } else if (panel === 'favorites') {
        this.clearMoveSelection()
        // 每次进入收藏面板都从服务端刷新，覆盖重命名等场景下可能变化的路径。
        this.loadFavorites()
      } else if (panel === 'search') {
        this.clearMoveSelection()
        // 搜索面板打开后自动聚焦，让用户可以直接输入。
        this.$nextTick(() => {
          if (this.$refs.searchInput) {
            this.$refs.searchInput.focus()
          }
        })
      }
    },
    toggleSidebar() {
      // v-show 只切换可见性，再次展开时不会重建树或触发额外请求。
      if (!this.sidebarCollapsed) {
        this.stopSidebarResize()
      }
      this.sidebarCollapsed = !this.sidebarCollapsed
    },
    clearSearch() {
      window.clearTimeout(this.searchTimer)
      this.keyword = ''
      this.searchResults = []
      this.searchLoading = false
    },
    queueSearch() {
      // 输入过程中做短防抖，减少连续请求；回车仍会立即触发 handleSearch。
      window.clearTimeout(this.searchTimer)
      this.searchTimer = window.setTimeout(() => {
        this.handleSearch()
      }, 300)
    },
    handleSearch() {
      const keyword = (this.keyword || '').trim()
      window.clearTimeout(this.searchTimer)
      if (!keyword) {
        this.searchResults = []
        this.searchLoading = false
        return
      }
      const seq = ++this.searchSeq
      this.searchLoading = true
      searchNotes(keyword).then(res => {
        // 只接收最后一次搜索请求结果，避免网络慢的旧请求覆盖新关键词结果。
        if (seq !== this.searchSeq) {
          return
        }
        this.searchResults = res.data || []
      }).finally(() => {
        if (seq === this.searchSeq) {
          this.searchLoading = false
        }
      })
    },
    handleNodeClick(data) {
      if (data.type === 'file') {
        this.openNote(data.path)
      } else {
        // 文件夹不是可编辑笔记，选中时只显示文件夹占位并清空正文相关状态。
        this.syncCurrentNoteToActiveTab()
        this.incrementNoteContextVersion()
        this.noteOpenSeq += 1
        this.activeNoteId = ''
        this.currentPath = data.path
        this.currentNodeType = data.type
        this.title = data.name
        this.content = ''
        this.hash = ''
        this.resourceBase = ''
        this.dirty = false
      }
    },
    handleMoveCheckChange(data, checked) {
      if (this.syncingMoveChecks || !this.$refs.tree) {
        return
      }
      const checkedNodes = this.$refs.tree.getCheckedNodes(false, false)
      let nextSelection = checkedNodes
      if (checked && data.type === 'directory') {
        // 目录移动会携带全部后代，一次仅允许选择一个目录。
        nextSelection = [data]
      } else if (checked && data.type === 'file' && checkedNodes.some(item => item.type === 'directory')) {
        // 从目录切换到文件时清除目录，随后可以继续勾选其他文件。
        nextSelection = [data]
      }
      this.moveSelection = nextSelection
      const nextKeys = nextSelection.map(item => item.path)
      if (nextKeys.length !== checkedNodes.length || checkedNodes.some(item => !nextKeys.includes(item.path))) {
        this.syncingMoveChecks = true
        this.$refs.tree.setCheckedKeys(nextKeys)
        this.$nextTick(() => {
          this.syncingMoveChecks = false
        })
      }
    },
    openMoveDialog() {
      if (!this.moveSelection.length || this.moveSubmitting) {
        return
      }
      // 默认选择当前筛选目录；若任一源项目已在该目录，则要求用户重新选择有效目标。
      this.moveTargetDirectory = this.selectedFolderPath || ''
      this.moveTargetSelected = !this.isInvalidMoveTarget(this.moveTargetDirectory)
      this.moveDialogVisible = true
    },
    handleMoveTargetClick(data) {
      if (data.disabled || this.isInvalidMoveTarget(data.path)) {
        return
      }
      this.moveTargetDirectory = data.path || ''
      this.moveTargetSelected = true
    },
    isInvalidMoveTarget(targetDirectory) {
      if (!this.moveSelection.length) {
        return false
      }
      return this.moveSelection.some(item => {
        // 任一项目已位于目标目录时，整批移动都会被后端拒绝。
        if (this.dirname(item.path) === targetDirectory) {
          return true
        }
        return item.type === 'directory'
          && (targetDirectory === item.path || targetDirectory.indexOf(item.path + '/') === 0)
      })
    },
    submitMove() {
      if (!this.moveTargetSelected || this.isInvalidMoveTarget(this.moveTargetDirectory)) {
        this.$modal.msgWarning('请选择其他目标文件夹')
        return
      }
      const sources = this.moveSelection.map(item => item.path)
      const sourceTypes = this.moveSelection.map(item => item.type)
      this.syncCurrentNoteToActiveTab()
      this.moveSubmitting = true
      if (sources.some((source, index) => this.isSameOrDescendantPath(this.currentPath, source, sourceTypes[index]))) {
        // 当前对象即将移动时立即推进版本，不等待接口返回，避免并发日记响应先落地。
        this.incrementNoteContextVersion()
      }
      // 受影响页签若正在保存，必须等旧路径保存完成后才能移动。
      const pendingSaves = this.openNotes
        .filter(note => sources.some((source, index) => this.isSameOrDescendantPath(note.path, source, sourceTypes[index])))
        .map(note => note.savePromise)
        .filter(Boolean)
      Promise.all(pendingSaves).then(() => moveNoteFiles({
        paths: sources,
        targetDirectory: this.moveTargetDirectory
      })).then(res => {
        const movedPaths = res.data || []
        // 响应顺序与请求一致，可据此更新当前编辑对象和筛选目录而无需重新读取正文。
        this.updatePathsAfterMove(sources, sourceTypes, movedPaths)
        this.clearMoveSelection()
        this.moveDialogVisible = false
        this.$modal.msgSuccess('移动成功')
        this.loadTree()
        this.loadFavorites()
      }).finally(() => {
        this.moveSubmitting = false
      })
    },
    updatePathsAfterMove(sources, sourceTypes, movedPaths) {
      sources.forEach((source, index) => {
        const movedPath = movedPaths[index]
        if (!movedPath) {
          return
        }
        this.updateNotePathReferences(source, sourceTypes[index], movedPath)
        this.openNotes.forEach(note => {
          note.path = this.replaceMovedPath(note.path, source, sourceTypes[index], movedPath)
        })
        this.currentPath = this.replaceMovedPath(this.currentPath, source, sourceTypes[index], movedPath)
        if (this.selectedFolderPath === source) {
          this.selectedFolderPath = movedPath
        } else if (sourceTypes[index] === 'directory' && this.selectedFolderPath.indexOf(source + '/') === 0) {
          this.selectedFolderPath = movedPath + this.selectedFolderPath.substring(source.length)
        }
      })
    },
    isSameOrDescendantPath(path, source, sourceType) {
      return path === source || (sourceType === 'directory' && path.indexOf(source + '/') === 0)
    },
    replaceMovedPath(path, source, sourceType, movedPath) {
      if (path === source) {
        return movedPath
      }
      if (sourceType === 'directory' && path.indexOf(source + '/') === 0) {
        return movedPath + path.substring(source.length)
      }
      return path
    },
    clearMoveSelection() {
      this.moveSelection = []
      if (this.$refs.tree) {
        this.syncingMoveChecks = true
        this.$refs.tree.setCheckedKeys([])
        this.$nextTick(() => {
          this.syncingMoveChecks = false
        })
      }
    },
    syncMoveSelectionWithTree() {
      const selectedPaths = this.moveSelection.map(item => item.path)
      // 树刷新会重建 Element UI 节点，只恢复当前筛选范围内仍存在的项目，保持视觉勾选与业务状态一致。
      const nextSelection = selectedPaths.map(path => this.findNodeByPath(this.visibleTreeData, path)).filter(Boolean)
      this.moveSelection = nextSelection
      this.$nextTick(() => {
        if (!this.$refs.tree) {
          return
        }
        this.syncingMoveChecks = true
        this.$refs.tree.setCheckedKeys(nextSelection.map(item => item.path))
        this.$nextTick(() => {
          this.syncingMoveChecks = false
        })
      })
    },
    resetMoveTarget() {
      this.moveTargetDirectory = ''
      this.moveTargetSelected = false
    },
    openNote(path) {
      this.loadNote(path)
    },
    handleOpenJournal() {
      if (this.journalOpening) {
        return
      }
      const openJournal = () => {
        // 用户可能连续确认多个弹窗，发请求前再次检查锁，确保始终只有一个日记请求。
        if (this.journalOpening) {
          return
        }
        // 请求期间仍允许用户继续操作；记录当前正文上下文，防止迟到响应覆盖后续编辑或导航。
        const context = {
          version: this.noteContextVersion,
          content: this.content,
          dirty: this.dirty
        }
        const openSeq = ++this.noteOpenSeq
        const colorSeq = ++this.colorRequestSeq
        this.journalOpening = true
        // 接口已经返回完整正文，直接打开可避免创建后再发起一次内容读取。
        openTodayJournal().then(res => {
          this.loadTree()
          this.readNoteColor(res.data, colorSeq)
          const contextUnchanged = this.noteContextVersion === context.version
            && this.content === context.content
            && this.dirty === context.dirty
            && this.noteOpenSeq === openSeq
          // 当前上下文已变化时仍创建日记页签，但不抢占用户正在操作的页签。
          this.applyNoteContent(res.data || {}, contextUnchanged)
        }).finally(() => {
          this.journalOpening = false
        })
      }
      openJournal()
    },
    openJournalSettings() {
      if (this.journalSettingsLoading) {
        return
      }
      this.journalSettingsLoading = true
      const showJournalSettings = () => {
        this.journalSettingsVisible = true
        this.$nextTick(() => {
          if (this.$refs.journalFolderTree) {
            this.$refs.journalFolderTree.setCurrentKey(this.journalDirectory)
          }
        })
      }
      getJournalSettings().then(res => {
        const data = res.data || {}
        this.journalDirectory = data.directory || ''
        showJournalSettings()
      }).catch(() => {
        // 已配置目录失效时仍开放设置入口，让用户可以从根目录重新选择并修复配置。
        this.journalDirectory = ''
        showJournalSettings()
        this.$modal.msgWarning('日记保存位置读取失败，请重新选择并保存目录')
      }).finally(() => {
        this.journalSettingsLoading = false
      })
    },
    handleJournalDirectoryClick(data) {
      this.journalDirectory = data.path || ''
    },
    saveJournalSettings() {
      if (this.journalSettingsSaving) {
        return
      }
      this.journalSettingsSaving = true
      updateJournalSettings({ directory: this.journalDirectory }).then(res => {
        const data = res.data || {}
        this.journalDirectory = data.directory || ''
        this.journalSettingsVisible = false
        this.$modal.msgSuccess('日记保存位置已更新')
      }).finally(() => {
        this.journalSettingsSaving = false
      })
    },
    loadNote(path) {
      const openedNote = this.findOpenNoteByPath(path)
      const seq = ++this.noteOpenSeq
      if (openedNote) {
        this.activateNoteTab(openedNote.id)
        return
      }
      // 重复点击只更新激活顺序，同一笔记的正文和颜色只读取一次。
      const pending = this.openingNotePaths[path]
      if (pending) {
        pending.seq = seq
        return
      }
      const request = { path, seq }
      const colorSeq = ++this.colorRequestSeq
      this.$set(this.openingNotePaths, path, request)
      getNoteContent(path).catch(() => null).then(res => {
        if (this.openingNotePaths[request.path] !== request) return
        this.$delete(this.openingNotePaths, request.path)
        if (!res || !res.data) {
          // 请求层已提示错误，重开失败后释放此前为选色保留的缓存。
          this.pruneNoteColors()
          return
        }
        const data = request.path === path ? res.data : { ...res.data, path: request.path }
        this.readNoteColor(data, colorSeq)
        // 并发打开多个笔记时全部生成页签，仅最后一次点击的笔记获得焦点。
        this.applyNoteContent(data, request.seq === this.noteOpenSeq)
      })
    },
    applyNoteContent(data, activate = true) {
      const openedNote = this.findOpenNoteByPath(data.path)
      if (openedNote) {
        if (activate) {
          this.activateNoteTab(openedNote.id)
        }
        return openedNote
      }
      const note = {
        id: 'note-tab-' + this.nextNoteTabId++,
        path: data.path,
        title: this.fileTitle(data.path),
        content: data.content || '',
        hash: data.hash || '',
        resourceBase: data.resourceBase || '',
        dirty: false,
        viewer: true,
        tocCollapsed: this.isMobileViewport(),
        savePromise: null
      }
      this.openNotes.push(note)
      if (activate) {
        this.activateNoteTab(note.id)
      }
      return note
    },
    findOpenNoteByPath(path) {
      return this.openNotes.find(note => note.path === path)
    },
    findOpenNoteById(id) {
      return this.openNotes.find(note => note.id === id)
    },
    syncCurrentNoteToActiveTab() {
      const note = this.findOpenNoteById(this.activeNoteId)
      if (!note) {
        return
      }
      note.path = this.currentPath
      note.title = this.title
      note.content = this.content
      note.hash = this.hash
      note.resourceBase = this.resourceBase
      note.dirty = this.dirty
      note.viewer = this.viewer
      note.tocCollapsed = this.tocCollapsed
    },
    activateNoteTab(id) {
      if (id === this.activeNoteId) {
        return
      }
      const note = this.findOpenNoteById(id)
      if (!note) {
        return
      }
      this.syncCurrentNoteToActiveTab()
      this.incrementNoteContextVersion()
      this.noteOpenSeq += 1
      this.activeNoteId = note.id
      // loadingNote 屏蔽编辑器因页签切换同步内容时触发的 change 事件。
      this.loadingNote = true
      this.currentPath = note.path
      this.currentNodeType = 'file'
      this.title = note.title
      this.content = note.content
      this.hash = note.hash
      this.resourceBase = note.resourceBase
      this.dirty = note.dirty
      this.viewer = note.viewer
      this.tocCollapsed = note.tocCollapsed
      this.$nextTick(() => {
        this.loadingNote = false
      })
    },
    requestCloseNoteTab(id) {
      const note = this.findOpenNoteById(id)
      if (!note) {
        return
      }
      if (id === this.activeNoteId) {
        this.syncCurrentNoteToActiveTab()
      }
      const close = () => this.closeNoteTab(id)
      if (note.dirty) {
        this.$confirm(`笔记“${note.title}”尚未保存，确认关闭？`, '提示', { type: 'warning' })
          .then(close)
          .catch(() => {})
        return
      }
      close()
    },
    closeNoteTab(id) {
      const index = this.openNotes.findIndex(note => note.id === id)
      if (index < 0) {
        return
      }
      const wasActive = this.activeNoteId === id
      this.openNotes.splice(index, 1)
      this.pruneNoteColors()
      if (!wasActive) {
        return
      }
      const nextNote = this.openNotes[index] || this.openNotes[index - 1]
      this.clearCurrentSelection()
      if (nextNote) {
        this.activateNoteTab(nextNote.id)
      }
    },
    handleFavorite() {
      if (!this.currentPath || this.currentNodeType !== 'file' || this.favoriteUpdating) {
        return
      }
      const favorite = !this.currentFavorite
      this.favoriteUpdating = true
      updateNoteFavorite({ path: this.currentPath, favorite }).then(res => {
        // 更新成功后重新读取收藏列表，按钮状态和收藏面板始终以服务端最终数据为准。
        return this.loadFavorites().then(refreshSucceeded => {
          if (refreshSucceeded) {
            this.$modal.msgSuccess(res.data === true ? '收藏成功' : '已取消收藏')
            return
          }
          this.$modal.msgWarning(res.data === true
            ? '收藏已成功，但列表刷新失败，请重新加载'
            : '收藏已取消，但列表刷新失败，请重新加载')
        })
      }).finally(() => {
        this.favoriteUpdating = false
      })
    },
    markDirty() {
      // 只有用户真实编辑正文时才置 dirty；加载笔记期间的同步事件会被忽略。
      if (!this.loadingNote) {
        this.incrementNoteContextVersion()
        this.dirty = true
        this.syncCurrentNoteToActiveTab()
      }
    },
    incrementNoteContextVersion() {
      this.noteContextVersion += 1
    },
    save() {
      this.syncCurrentNoteToActiveTab()
      const note = this.findOpenNoteById(this.activeNoteId)
      if (!note) {
        return Promise.resolve()
      }
      if (note.savePromise) {
        return note.savePromise
      }
      const savingPath = note.path
      const savingContent = note.content
      const colorSeq = ++this.colorRequestSeq
      const request = saveNoteContent({
        path: savingPath,
        content: savingContent,
        lastKnownHash: note.hash
      }).then(res => {
        const data = res.data || {}
        // 路径已被移动或重命名时，迟到的保存响应不得覆盖页签的新路径状态。
        if (note.path !== savingPath) {
          return
        }
        // 页签关闭后，迟到的正文保存响应只更新仍在使用的颜色缓存。
        if (this.noteColors[savingPath]) {
          this.readNoteColor(data, colorSeq)
        }
        if (data.path !== note.path && note.id === this.activeNoteId) {
          this.incrementNoteContextVersion()
        }
        note.path = data.path
        note.hash = data.hash || ''
        note.resourceBase = data.resourceBase || note.resourceBase
        // 保存期间继续编辑时仅更新服务端 hash，保留未保存标记等待下一次保存。
        note.dirty = note.content !== savingContent
        if (note.id === this.activeNoteId) {
          this.currentPath = note.path
          this.hash = note.hash
          this.resourceBase = note.resourceBase
          this.dirty = note.dirty
        }
        this.$modal.msgSuccess('保存成功')
        this.loadTree()
      }).finally(() => {
        if (note.savePromise === request) {
          note.savePromise = null
        }
      })
      note.savePromise = request
      return request
    },
    handleEditorBlur() {
      // 保持轻量自动保存：编辑器失焦且正文有改动时保存。
      if (this.dirty && !this.moveSubmitting) {
        this.save()
      }
    },
    handleCreate(type) {
      const base = this.selectedDirectory()
      const label = type === 'directory' ? '文件夹名称' : '笔记名称'
      this.$prompt(label, '新建', {
        confirmButtonText: '确定',
        cancelButtonText: '取消',
        inputPattern: /^(?!\s*$).+/,
        inputErrorMessage: label + '不能为空'
      }).then(({ value }) => {
        const path = this.joinPath(base, type === 'directory' ? value : this.ensureMd(value))
        createNoteFile({ path, type, content: '' }).then(res => {
          this.$modal.msgSuccess('创建成功')
          this.loadTree()
          if (type === 'file') {
            this.loadNote(res.data.path)
          }
        })
      }).catch(() => {})
    },
    handleDelete() {
      const path = this.currentPath
      const type = this.currentNodeType
      this.$confirm(`确认删除 ${path}？`, '提示', { type: 'warning' }).then(() => {
        // 删除确认即代表用户要离开当前对象，先失效仍在途的日记响应。
        this.incrementNoteContextVersion()
        deleteNoteFile(path).then(() => {
          this.$modal.msgSuccess('删除成功')
          this.closeDeletedNoteTabs(path, type)
          this.loadTree()
          this.loadFavorites()
        })
      }).catch(() => {})
    },
    handleDownload() {
      const path = this.currentPath
      downloadNoteFile(path).then(blob => {
        saveAs(blob, this.basename(path))
      })
    },
    handleTitleBlur() {
      this.renameByTitle(this.title)
    },
    renameByTitle(value) {
      if (!this.currentPath || this.renamingTitle) {
        return
      }
      const name = (value || '').trim()
      const oldName = this.currentNodeType === 'file' ? this.fileTitle(this.currentPath) : this.basename(this.currentPath)
      if (!name) {
        // 空标题不发起重命名，直接恢复原名称。
        this.title = oldName
        return
      }
      if (name === oldName) {
        return
      }
      this.renamingTitle = true
      const oldPath = this.currentPath
      const type = this.currentNodeType
      const activeNoteId = this.activeNoteId
      const targetNote = this.findOpenNoteById(activeNoteId)
      const parent = this.dirname(oldPath)
      // 文件标题显示时不带 .md，但落盘仍保持 Markdown 文件后缀；文件夹则直接使用输入名称。
      const nextName = this.currentNodeType === 'file' ? this.ensureMd(name) : name
      renameNoteFile({ path: oldPath, newPath: this.joinPath(parent, nextName) }).then(res => {
        const data = res.data || {}
        this.incrementNoteContextVersion()
        this.updatePathsAfterRename(oldPath, data.path, type)
        if (this.activeNoteId === activeNoteId || (!activeNoteId && this.currentPath === data.path)) {
          this.currentPath = data.path
          this.currentNodeType = data.type
          this.title = data.type === 'file' ? this.fileTitle(data.path) : this.basename(data.path)
          this.syncCurrentNoteToActiveTab()
        }
        this.$modal.msgSuccess('标题已更新')
        this.loadTree()
        this.loadFavorites()
      }).catch(() => {
        if (targetNote) {
          targetNote.title = oldName
        }
        if (this.activeNoteId === activeNoteId) {
          this.title = oldName
        }
      }).finally(() => {
        this.renamingTitle = false
      })
    },
    updatePathsAfterRename(oldPath, newPath, type) {
      this.updateNotePathReferences(oldPath, type, newPath)
      this.openNotes.forEach(note => {
        note.path = this.replaceMovedPath(note.path, oldPath, type, newPath)
        note.title = this.fileTitle(note.path)
      })
      this.currentPath = this.replaceMovedPath(this.currentPath, oldPath, type, newPath)
      this.selectedFolderPath = this.replaceMovedPath(this.selectedFolderPath, oldPath, type, newPath)
    },
    closeDeletedNoteTabs(path, type) {
      this.updateNotePathReferences(path, type)
      const activeIndex = this.openNotes.findIndex(note => note.id === this.activeNoteId)
      this.openNotes = this.openNotes.filter(note => !this.isSameOrDescendantPath(note.path, path, type))
      if (this.activeNoteId && this.findOpenNoteById(this.activeNoteId)) {
        return
      }
      const nextNote = this.openNotes[activeIndex] || this.openNotes[activeIndex - 1]
      this.clearCurrentSelection()
      if (nextNote) {
        this.activateNoteTab(nextNote.id)
      }
    },
    selectedDirectory() {
      const selectedNode = this.$refs.tree && this.$refs.tree.getCurrentNode()
      // 页签、搜索和收藏也会更新当前笔记；只有主树的有效当前节点才能作为新建位置。
      const visibleSelectedNode = selectedNode
        ? this.findNodeByPath(this.visibleTreeData, selectedNode.path)
        : null
      if (visibleSelectedNode) {
        return visibleSelectedNode.type === 'directory'
          ? visibleSelectedNode.path
          : this.dirname(visibleSelectedNode.path)
      }
      return this.selectedFolderPath || ''
    },
    ensureMd(name) {
      return name.endsWith('.md') ? name : name + '.md'
    },
    fileTitle(path) {
      return this.basename(path).replace(/\.md$/i, '')
    },
    basename(path) {
      const parts = (path || '').split('/')
      return parts[parts.length - 1] || ''
    },
    dirname(path) {
      const index = (path || '').lastIndexOf('/')
      return index > -1 ? path.substring(0, index) : ''
    },
    joinPath(parent, name) {
      return parent ? parent + '/' + name : name
    }
  }
}
</script>

<style scoped lang="scss">
.note-page {
  display: flex;
  height: calc(100vh - 84px);
  min-height: 640px;
  padding: 0;
  background: #fff;
  border: 1px solid #ebeef5;
  overflow: hidden;
}

.note-rail {
  width: 48px;
  flex: 0 0 48px;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 18px;
  padding-top: 14px;
  color: #7d7d7d;
  background: #f6f6f6;
  border-right: 1px solid #e6e6e6;
}

.note-rail i {
  width: 30px;
  height: 30px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border-radius: 6px;
  font-size: 18px;
  cursor: pointer;
}

.note-rail i:hover,
.note-rail i.active {
  color: #303133;
  background: #e9e9e9;
}

.note-rail .sidebar-toggle {
  margin-top: auto;
  margin-bottom: 14px;
}

.favorite-rail {
  width: calc(100% - 8px);
  min-height: 0;
  flex: 1;
  display: flex;
  flex-direction: column;
}

.favorite-rail::before {
  content: '';
  width: 26px;
  height: 1px;
  flex-shrink: 0;
  margin: 0 auto 8px;
  background: #bfc3c7;
}

.favorite-shortcuts {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 7px;
  padding: 7px 0;
  overflow: hidden auto;
  scrollbar-width: thin;
  border-radius: 6px;
}

.favorite-shortcut {
  position: relative;
  display: inline-flex;
  flex: 0 0 28px;
  align-items: center;
  justify-content: center;
  width: 28px;
  height: 28px;
  padding: 0;
  border: 0;
  border-radius: 50%;
  color: #303538;
  font-size: 14px;
  line-height: 1;
  cursor: pointer;
}

.favorite-shortcut-label {
  font-size: 11px;
  letter-spacing: 0.5px;
  white-space: nowrap;
}

.favorite-shortcut .el-icon-check {
  position: absolute;
  right: -4px;
  bottom: -3px;
  width: 9px;
  height: 9px;
  border-radius: 50%;
  background: #643d5a;
  color: #fff;
  font-size: 8px;
  font-weight: bold;
  line-height: 9px;
}

.favorite-shortcut:focus-visible {
  outline: 1px solid #54797e;
  outline-offset: 1px;
}

.note-sidebar {
  width: var(--note-sidebar-width);
  flex: 0 0 var(--note-sidebar-width);
  background: #f7f7f7;
  border-right: 1px solid #dedede;
  overflow: hidden;
  display: flex;
  flex-direction: column;
}

.sidebar-resizer {
  position: relative;
  z-index: 1;
  width: 6px;
  flex: 0 0 6px;
  margin-left: -1px;
  cursor: col-resize;
}

.sidebar-resizer::after {
  content: '';
  position: absolute;
  top: 0;
  bottom: 0;
  left: 2px;
  width: 2px;
  background: transparent;
}

.sidebar-resizer:hover::after,
.is-sidebar-resizing .sidebar-resizer::after {
  background: #409eff;
}

.is-sidebar-resizing,
.is-sidebar-resizing * {
  cursor: col-resize !important;
  user-select: none !important;
}

.sidebar-toolbar {
  padding: 5px;
}

.sidebar-toolbar ::v-deep .el-input__inner {
  height: 40px;
  line-height: 40px;
  border-color: #dcdfe6;
  border-radius: 7px;
  background: #fff;
  color: #606266;
}

.sidebar-actions {
  display: flex;
  // 侧栏宽度不足时允许操作入口换行，避免移动按钮被父级裁剪。
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  padding: 0 16px 10px;
}

.sidebar-actions .el-button {
  // 按钮间距统一由 flex gap 控制，避免 Element UI 默认左边距重复叠加。
  margin-left: 0;
  border-color: transparent;
  background: transparent;
  color: #606266;
}

.folder-filter-btn {
  max-width: 140px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.folder-filter-tree {
  max-height: 320px;
  overflow: auto;
  background: #fff;
}

.move-summary {
  margin-bottom: 10px;
  color: #606266;
  font-size: 13px;
}

.move-folder-tree {
  max-height: 360px;
  overflow: auto;
}

.journal-settings-label {
  color: #303133;
  font-weight: 600;
}

.journal-settings-help {
  margin: 6px 0 12px;
  color: #909399;
  font-size: 13px;
}

.journal-folder-tree {
  max-height: 360px;
  overflow: auto;
}

.move-folder-tree .tree-node.disabled {
  color: #c0c4cc;
  cursor: not-allowed;
}

.folder-filter-tree ::v-deep .el-tree-node__content {
  height: 28px;
  border-radius: 5px;
}

.folder-filter-tree ::v-deep .el-tree-node__content:hover {
  background: #f5f7fa;
}

.sidebar-body {
  flex: 1;
  min-height: 0;
  overflow: hidden;
}

.note-tree,
.search-results,
.favorite-results {
  flex: 1;
  height: 100%;
  overflow: auto;
  padding: 10px;
}

.note-tree ::v-deep .el-tree {
  background: transparent;
}

.note-tree ::v-deep .el-tree-node__content {
  height: 28px;
  border-radius: 5px;
  color: #606266;
}

.note-tree ::v-deep .el-tree-node__content:hover {
  background: #ededed;
}

.tree-node {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
}

.tree-node.active {
  width: 100%;
  height: 24px;
  padding-right: 8px;
  border-radius: 5px;
  color: #303133;
  background: #e2e2e2;
}

.tree-label {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: 14px;
}

.search-item {
  padding: 9px 10px;
  cursor: pointer;
}

.search-item,
.favorite-item {
  border-radius: 6px;
}

.favorite-item {
  display: flex;
  align-items: flex-start;
}

.favorite-open {
  flex: 1;
  min-width: 0;
  padding: 9px 10px;
  border: 0;
  border-radius: inherit;
  background: transparent;
  text-align: left;
  font: inherit;
  cursor: pointer;
}

.favorite-open span {
  display: block;
  overflow-wrap: anywhere;
}

.favorite-color-picker {
  margin: 6px 4px 0 0;
}

.search-item:hover,
.favorite-item:hover {
  background: #ededed;
}

.search-title,
.favorite-title {
  font-weight: 600;
  color: #303133;
}

.search-path,
.search-snippet,
.favorite-path {
  margin-top: 4px;
  font-size: 12px;
  color: #909399;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.favorite-path {
  // 收藏面板需要展示完整路径，长路径允许换行而不是省略。
  white-space: normal;
  overflow-wrap: anywhere;
}

.search-empty,
.favorite-empty {
  color: #a8a8a8;
  font-size: 12px;
  font-weight: 600;
}

.note-workspace {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  background: #fff;
}

.note-tabs {
  display: flex;
  flex: 0 0 36px;
  min-width: 0;
  height: 36px;
  overflow-x: auto;
  overflow-y: hidden;
  border-bottom: 1px solid #e4e7ed;
  background: #f7f7f7;
}

.note-tab {
  display: inline-flex;
  flex: 0 0 auto;
  align-items: center;
  gap: 6px;
  min-width: 120px;
  max-width: 220px;
  padding: 0 10px;
  border-right: 1px solid #e4e7ed;
  color: #606266;
  font-size: 13px;
  cursor: pointer;
}

.note-tab:hover {
  background: #fff;
}

.note-tab.active {
  color: #303133;
  background: #fff;
  box-shadow: inset 0 2px 0 #409eff;
}

.note-tab-title {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.note-tab-dirty {
  width: 7px;
  height: 7px;
  flex: 0 0 7px;
  border-radius: 50%;
  background: #e6a23c;
}

.note-tab-close {
  flex: 0 0 auto;
  padding: 2px;
  border-radius: 50%;
}

.note-tab-close:hover {
  color: #fff;
  background: #909399;
}

.workspace-topbar {
  height: 44px;
  flex: 0 0 44px;
  display: grid;
  grid-template-columns: 110px minmax(0, 1fr) auto;
  align-items: center;
  gap: 12px;
  padding: 0 18px;
  border-bottom: 1px solid #eeeeee;
  color: #909399;
}

.workspace-nav {
  display: flex;
  gap: 8px;
}

.workspace-nav .el-button {
  padding: 0;
  color: #909399;
}

.workspace-title-input {
  overflow: hidden;
}

.workspace-title-input ::v-deep .el-input__inner {
  height: 30px;
  border: none;
  text-align: center;
  font-size: 14px;
  font-weight: 600;
  color: #606266;
  background: transparent;
}

.workspace-title-input.is-disabled ::v-deep .el-input__inner {
  background: transparent;
  color: #909399;
}

.workspace-actions {
  display: flex;
  align-items: center;
  gap: 8px;
}

// 已收藏时仅突出星标图标，未收藏状态继续沿用 Element UI 默认颜色。
.favorite-button.is-favorite {
  color: #E6A23C;
}

.note-toolbar {
  // display: flex;
  // align-items: center;
  padding: 10px 24px;
}

.title-input {
  width: min(880px, 100%);
}

.path-title {
  font-size: 12px;
  color: #909399;
  font-weight: 500;
  overflow-wrap: anywhere;
}

.title-input ::v-deep .el-input__inner {
  height: 52px;
  border: none;
  padding: 0;
  font-size: 34px;
  line-height: 52px;
  font-weight: 700;
  color: #2f2f2f;
  background: transparent;
}

.title-input.is-disabled ::v-deep .el-input__inner {
  background: transparent;
  color: #b0b0b0;
}

.note-canvas {
  flex: 1;
  min-height: 0;
  overflow: auto;
}

.editor-wrap {
  flex: 1;
  min-height: 0;
  padding: 24px 2vw 48px;
}

.note-empty {
  flex: 1;
  padding-top: 18vh;
}

.note-folder-empty {
  width: min(880px, calc(100% - 80px));
  min-height: 360px;
  margin: 56px auto;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  color: #909399;
}

.note-folder-empty i {
  font-size: 76px;
  color: #c0c4cc;
}

.folder-name {
  max-width: 80%;
  margin-top: 12px;
  font-size: 14px;
  color: #606266;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

@media (max-width: 960px) {
  .note-page {
    flex-direction: column;
    height: auto;
    min-height: 0;
  }

  .note-rail {
    width: 100%;
    flex: 0 0 auto;
    flex-direction: row;
    flex-wrap: wrap;
    gap: 0 18px;
    padding: 6px 12px;
    border-right: none;
    border-bottom: 1px solid #e6e6e6;
  }

  .note-rail .sidebar-toggle {
    margin-top: 0;
    margin-bottom: 0;
    margin-left: auto;
  }

  .favorite-rail {
    order: 1;
    flex: 0 0 100%;
    min-width: 0;
    margin-top: 6px;
  }

  .favorite-rail::before {
    width: 100%;
    margin-bottom: 4px;
  }

  .favorite-shortcuts {
    flex-direction: row;
    min-height: 34px;
    padding: 3px 6px;
    overflow: auto hidden;
  }

  .note-sidebar {
    width: 100%;
    flex-basis: auto;
    height: 320px;
    border-right: none;
    border-bottom: 1px solid #e6e8eb;
    padding-right: 0;
    padding-bottom: 12px;
  }

  .sidebar-resizer {
    display: none;
  }

  .workspace-topbar {
    grid-template-columns: auto minmax(0, 1fr);
    flex-basis: auto;
    height: auto;
    min-height: 44px;
  }

  .workspace-actions {
    grid-column: 1 / -1;
    flex-wrap: wrap;
    padding-bottom: 10px;
  }

  .note-toolbar {
    padding: 14px 18px 0;
  }

  .title-input ::v-deep .el-input__inner {
    height: 42px;
    font-size: 26px;
  }

  .editor-wrap {
    padding: 18px;
  }

  .note-canvas {
    flex: none;
    max-height: 70vh;
  }
}
</style>
