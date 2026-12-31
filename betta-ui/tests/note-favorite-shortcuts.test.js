const assert = require('assert')
const fs = require('fs')
const path = require('path')
const babel = require('@babel/core')
const compiler = require('vue-template-compiler')
const Vue = require('vue')

const views = path.resolve(__dirname, '../src/views/note')
global.window = { innerWidth: 1280, removeEventListener() {} }
Vue.config.silent = true

// 直接加载生产组件及模板，只替换网络请求，无需启动后端或安装测试框架。
function loadModule(file, modules = {}) {
  let source = fs.readFileSync(path.join(views, file), 'utf8')
  let template
  if (file.endsWith('.vue')) {
    const parts = compiler.parseComponent(source)
    source = parts.script.content
    template = compiler.compile(parts.template.content)
    assert.deepStrictEqual(template.errors, [])
  }
  const { code } = babel.transformSync(source, {
    configFile: false, babelrc: false, plugins: ['@babel/plugin-transform-modules-commonjs']
  })
  const out = { exports: {} }
  new Function('module', 'exports', 'require', code)(out, out.exports, id => {
    assert.ok(Object.prototype.hasOwnProperty.call(modules, id), '未配置的组件依赖 ' + id)
    return modules[id]
  })
  if (template) {
    out.exports.default.render = new Function(template.render)
    out.exports.default.staticRenderFns = template.staticRenderFns.map(body => new Function(body))
  }
  return out.exports
}

function findNodes(root, predicate) {
  return (predicate(root) ? [root] : []).concat(...(root.children || []).map(child => findNodes(child, predicate)))
}

function deferred() {
  let resolve
  let reject
  const promise = new Promise((onResolve, onReject) => {
    resolve = onResolve
    reject = onReject
  })
  return { promise, resolve, reject }
}

const flush = () => new Promise(resolve => setImmediate(resolve))

async function run() {
  const a = '甲/6. 问数.md'
  const b = '乙/6. 问数.md'
  const notes = [
    { path: '1. 你好.md', color: 'sage' }, { path: a, color: 'amber' }, { path: b, color: 'rose' },
    { path: '1.2. NL2SQL.md', color: 'lavender' }, { path: '123.45.MD' }, { path: '2. 𠮷祥.md' },
    { path: '１. 你好.md' }, { path: '333.md', color: 'unknown' }, { path: '归档/007.MD' }, { path: '１２３.md' },
    { path: '清.md' }, { path: '清华大学.md' }, { path: '3. 林业资料汇总.md' }
  ].map(note => ({ ...note, name: path.basename(note.path) }))
  const contentReads = []
  const colorWrites = []
  let list = () => Promise.resolve({ data: notes })
  let write = deferred()
  const api = {
    getNoteTree: () => Promise.resolve({ data: [] }),
    getFavoriteNotes: () => list(),
    getNoteContent: notePath => {
      contentReads.push(notePath)
      const note = notes.find(item => item.path === notePath)
      return Promise.resolve({ data: { path: notePath, color: note && note.color, content: '原文', hash: '原版本' } })
    },
    updateNoteColor: payload => {
      colorWrites.push(payload)
      return write.promise
    }
  }
  const colors = loadModule('noteColors.js')
  const picker = loadModule('NoteColorPicker.vue', { './noteColors': colors })
  const page = new Vue(loadModule('index.vue', {
    'file-saver': {}, '@/components/NoteMarkdown': {}, './NoteColorPicker': picker,
    './noteColors': colors, '@/api/note': api
  }).default)
  const warnings = []
  page.$modal = { msgSuccess() {}, msgWarning(message) { warnings.push(message) } }
  await flush()
  assert.strictEqual(page.favoriteShortcuts[4].color, 'slate')
  assert.strictEqual(page.favoriteShortcuts[7].color, 'slate')
  page.activePanel = 'favorites'
  page.toggleSidebar()
  const tooltips = () => findNodes(page._render(), n => n.tag === 'el-tooltip' && n.children.some(
    child => child.data && child.data.staticClass === 'favorite-shortcut'
  ))
  const buttons = () => tooltips().map(tip => tip.children[0])
  const checkedPaths = () => tooltips()
    .filter(tip => tip.children[0].children.some(child => child.data && child.data.staticClass === 'el-icon-check'))
    .map(tip => tip.data.attrs.content)
  const visiblePaths = () => tooltips().filter(tip => tip.data.attrs.value).map(tip => tip.data.attrs.content)
  assert.strictEqual(buttons().length, notes.length)
  const labels = buttons().map(button => {
    const label = button.children.find(child => child.data && child.data.staticClass === 'favorite-shortcut-label')
    return label ? label.children[0].text : ''
  })
  assert.deepStrictEqual(labels, [
    '你好', '问数', '问数', 'NL', '', '𠮷祥', '你好', '33', '00', '１２',
    '清', '清华', '林业'
  ])
  assert.ok(buttons()[4].children.some(child => child.data && child.data.staticClass === 'el-icon-document'))
  assert.deepStrictEqual(checkedPaths(), [])
  assert.ok(buttons().every(button => button.data.attrs.title === undefined))
  assert.ok(tooltips().every(tip => 'manual' in tip.data.attrs && tip.data.attrs.transition === ''))
  assert.deepStrictEqual(visiblePaths(), [])
  buttons()[1].data.on.mouseenter()
  assert.deepStrictEqual(visiblePaths(), [a])
  buttons()[1].data.on.mouseleave()
  buttons()[2].data.on.mouseenter()
  assert.deepStrictEqual(visiblePaths(), [b])
  buttons()[2].data.on.mouseleave()
  assert.deepStrictEqual(visiblePaths(), [])
  buttons()[1].data.on.focus()
  assert.deepStrictEqual(visiblePaths(), [a])
  buttons()[1].data.on.blur()
  assert.deepStrictEqual(visiblePaths(), [])
  buttons()[1].data.on.click()
  await flush()
  assert.strictEqual(page.currentPath, a)
  assert.strictEqual(buttons()[1].data.attrs['aria-current'], 'page')
  assert.deepStrictEqual(checkedPaths(), [a])
  page.content = '尚未保存的正文'
  page.markDirty()
  buttons()[2].data.on.click()
  await flush()
  assert.deepStrictEqual(checkedPaths(), [b])
  buttons()[1].data.on.click()
  assert.strictEqual(page.content, '尚未保存的正文')
  assert.strictEqual(page.dirty, true)
  assert.deepStrictEqual(contentReads, [a, b])
  page.toggleSidebar()

  const pickerNodes = () => findNodes(page._render(), n => n.componentOptions && n.componentOptions.Ctor.options.name === 'NoteColorPicker')
  const pickers = pickerNodes()
  assert.strictEqual(pickers.length, notes.length + 1)
  assert.ok(pickers.every(n => n.data.directives.some(d => d.name === 'hasPermi' && d.value.includes('system:note:edit'))))
  const saving = pickers[1].componentOptions.listeners.change('teal')
  await page.setNoteColor(a, 'sage')
  assert.deepStrictEqual(colorWrites, [{ path: a, color: 'teal' }])
  assert.strictEqual(page.noteColors[a].color, 'amber')
  const stale = deferred()
  list = () => stale.promise
  const refresh = page.loadFavorites()
  page.openNote(b)
  write.resolve({ data: { path: a, color: 'teal' } })
  await saving
  stale.resolve({ data: notes })
  await refresh
  assert.strictEqual(page.currentPath, b)
  assert.strictEqual(page.noteColors[b].color, 'rose')
  assert.strictEqual(page.favoriteShortcuts[1].color, 'teal')
  page.openNote(a)
  assert.strictEqual(page.content, '尚未保存的正文')
  assert.strictEqual(page.hash, '原版本')
  assert.strictEqual(page.dirty, true)

  page.openNote('普通笔记.md')
  await flush()
  assert.deepStrictEqual(checkedPaths(), [])
  assert.strictEqual(pickerNodes().pop().componentOptions.propsData.value, 'slate')
  write = deferred()
  const firstDefault = pickerNodes().pop().componentOptions.listeners.change('slate')
  assert.deepStrictEqual(colorWrites[1], { path: '普通笔记.md', color: 'slate' })
  write.resolve({ data: colorWrites[1] })
  await firstDefault
  write = deferred()
  const failure = page.setNoteColor('普通笔记.md', 'sage')
  write.reject(new Error('模拟保存失败'))
  await failure
  assert.strictEqual(page.noteColors['普通笔记.md'].color, 'slate')
  assert.strictEqual(page.noteColors['普通笔记.md'].saving, false)

  // 异常响应不能污染色板。连续重试时，每次操作都应能结束并保留已确认的颜色。
  const invalidResponses = [null, {}, { color: 'unknown' }, { color: ['rose'] }]
  for (const data of invalidResponses) {
    write = deferred()
    const invalid = page.setNoteColor(a, 'sage')
    write.resolve({ data })
    await invalid
    assert.strictEqual(page.favoriteShortcuts[1].color, 'teal')
    assert.strictEqual(page.favoriteShortcuts[1].saving, false)
  }
  assert.strictEqual(warnings.length, invalidResponses.length)

  // 关闭时仍在保存的颜色先保留，完成后释放。迟到的正文保存响应不能重新创建缓存。
  const lateSave = deferred()
  api.saveNoteContent = () => lateSave.promise
  const savingBody = page.save()
  write = deferred()
  const savingColor = page.setNoteColor('普通笔记.md', 'sage')
  page.closeNoteTab(page.activeNoteId)
  assert.ok(page.noteColors['普通笔记.md'].saving)
  write.resolve({ data: { path: '普通笔记.md', color: 'sage' } })
  await savingColor
  assert.strictEqual(page.noteColors['普通笔记.md'], undefined)
  lateSave.resolve({ data: { path: '普通笔记.md', color: 'slate' } })
  await savingBody
  assert.strictEqual(page.noteColors['普通笔记.md'], undefined)
  const cachedPaths = Object.keys(page.noteColors)
  for (let i = 0; i < 25; i++) {
    page.openNote('临时笔记' + i + '.md')
    await flush()
    page.closeNoteTab(page.activeNoteId)
  }
  assert.deepStrictEqual(Object.keys(page.noteColors), cachedPaths)

  // 重开失败时，若选色已结束，最后一个读取请求也应释放关闭页签的缓存。
  const readContent = api.getNoteContent
  const scratch = '重开失败.md'
  page.openNote(scratch)
  await flush()
  write = deferred()
  const pendingColor = page.setNoteColor(scratch, 'sage')
  page.closeNoteTab(page.activeNoteId)
  const reopening = deferred()
  api.getNoteContent = () => reopening.promise
  page.openNote(scratch)
  write.resolve({ data: { path: scratch, color: 'sage' } })
  await pendingColor
  assert.strictEqual(page.noteColors[scratch].color, 'sage')
  reopening.reject(new Error('模拟重开失败'))
  await flush()
  assert.strictEqual(page.openingNotePaths[scratch], undefined)
  assert.strictEqual(page.noteColors[scratch], undefined)
  api.getNoteContent = readContent

  // 文件操作成功、后续收藏刷新失败时，快捷入口仍与实际文件路径一致。
  page.openNote(a)
  list = () => Promise.reject(new Error('收藏刷新超时'))
  page.updatePathsAfterRename('甲', '资料', 'directory')
  assert.strictEqual(await page.loadFavorites(), false)
  assert.deepStrictEqual(checkedPaths(), ['资料/6. 问数.md'])
  assert.strictEqual(page.currentFavorite, true)
  assert.strictEqual(page.noteColors['资料/6. 问数.md'].color, 'teal')
  page.updatePathsAfterMove(['资料/6. 问数.md'], ['file'], ['归档/问数.md'])
  assert.strictEqual(await page.loadFavorites(), false)
  assert.strictEqual(page.favoriteShortcuts[1].name, '问数.md')
  assert.strictEqual(page.favoriteShortcuts[1].color, 'teal')
  assert.strictEqual(tooltips()[1].data.attrs.content, '归档/问数.md')
  assert.strictEqual(page.noteColors['归档/问数.md'].color, 'teal')
  page.closeDeletedNoteTabs('归档', 'directory')
  assert.strictEqual(await page.loadFavorites(), false)
  assert.ok(!tooltips().some(tip => tip.data.attrs.content.startsWith('归档/')))
  assert.strictEqual(page.noteColors['归档/问数.md'], undefined)
  assert.strictEqual(page.noteColors[b].color, 'rose')

  // 移动和删除期间返回的旧读取不能恢复旧路径，重复点击新路径应复用在途请求。
  const original = notes[0].path
  const moved = '新目录/' + original
  const opening = deferred()
  let reads = 0
  api.getNoteContent = () => {
    reads++
    return opening.promise
  }
  page.openNote(original)
  page.updatePathsAfterMove([original], ['file'], [moved])
  assert.strictEqual(await page.loadFavorites(), false)
  page.openNote(b)
  page.openNote(moved)
  opening.resolve({ data: notes[0] })
  await flush()
  assert.strictEqual(reads, 1)
  assert.deepStrictEqual(checkedPaths(), [moved])
  assert.strictEqual(page.currentFavorite, true)
  assert.strictEqual(page.findOpenNoteByPath(original), undefined)
  assert.strictEqual(page.noteColors[original], undefined)
  assert.strictEqual(page.noteColors[moved].color, 'sage')
  page.closeNoteTab(page.activeNoteId)
  const deleted = deferred()
  api.getNoteContent = () => deleted.promise
  page.openNote(moved)
  page.closeDeletedNoteTabs('新目录', 'directory')
  assert.strictEqual(await page.loadFavorites(), false)
  deleted.resolve({ data: { path: moved, color: 'sage' } })
  await flush()
  assert.strictEqual(page.findOpenNoteByPath(moved), undefined)
  assert.strictEqual(page.noteColors[moved], undefined)
  assert.deepStrictEqual(Object.keys(page.openingNotePaths), [])
  api.getNoteContent = readContent

  // 从星标取消最后一篇再重新收藏，验证分隔线所在的快捷区随列表显隐，并恢复文件颜色。
  page.openNote(b)
  let favoriteList = notes.filter(note => note.path === b)
  list = () => Promise.resolve({ data: favoriteList })
  await page.loadFavorites()
  const rail = () => findNodes(page._render(), n => n.data && n.data.staticClass === 'favorite-rail')
  assert.strictEqual(rail().length, 1)
  api.updateNoteFavorite = ({ path: target, favorite }) => {
    favoriteList = favorite ? favoriteList.concat(notes.find(n => n.path === target)) : favoriteList.filter(n => n.path !== target)
    return Promise.resolve({ data: favorite })
  }
  page.handleFavorite()
  await flush()
  assert.strictEqual(rail().length, 0)
  assert.ok(!page.favoriteShortcuts.some(n => n.path === b))
  assert.strictEqual(page.noteColors[b].color, 'rose')
  page.handleFavorite()
  await flush()
  assert.strictEqual(rail().length, 1)
  assert.strictEqual(page.favoriteShortcuts.find(n => n.path === b).color, 'rose')
  page.closeNoteTab(page.activeNoteId)
  assert.strictEqual(page.noteColors[b].color, 'rose')
  favoriteList = []
  await page.loadFavorites()
  assert.strictEqual(page.noteColors[b], undefined)
  console.log('收藏快捷入口文字、页签草稿、选色、路径、缓存和乱序响应回归通过')
}

run().catch(error => {
  console.error(error)
  process.exitCode = 1
})
