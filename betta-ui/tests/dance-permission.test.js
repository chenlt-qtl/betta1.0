const assert = require('assert')
const fs = require('fs')
const vm = require('vm')

// 复用实际的路径匹配器和路由守卫，仅替代浏览器与登录环境。
const validate = fs.readFileSync('src/utils/validate.js', 'utf8').replace(/^export /gm, '')
const permission = fs.readFileSync('src/permission.js', 'utf8').replace(/^import .*$/gm, '')

function navigate(fullPath, token) {
  let guard
  const calls = []
  vm.runInNewContext(validate + '\n' + permission, {
    router: { beforeEach(fn) { guard = fn }, afterEach() {} },
    NProgress: { configure() {}, start() {}, done() {} },
    getToken: () => token,
    store: { getters: { roles: [], isLock: false }, dispatch() {} }
  })
  const path = fullPath.split('?')[0]
  guard({ path, fullPath, meta: { title: '跳舞' } }, {}, target => calls.push(target))
  return calls
}

assert.deepStrictEqual(navigate('/dance'), [undefined])
assert.deepStrictEqual(navigate('/dance?from=share'), [undefined])
assert.deepStrictEqual(navigate('/dance', 'token'), [undefined])
assert.deepStrictEqual(navigate('/auto-login?ticket=test'), [undefined])
for (const path of ['/index', '/dance/admin', '/dance-other']) {
  assert.deepStrictEqual(navigate(path), [`/login?redirect=${encodeURIComponent(path)}`])
}
console.log('跳舞页免登录和受保护路由重定向测试通过')
