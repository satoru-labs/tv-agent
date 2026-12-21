import { gcm } from './gcm.js'

const $ = id => document.getElementById(id)
const fields = ['provider','endpoint','model'].map($)
const input = $('key'), list = $('models'), full = $('full')
const token = location.hash.slice(1).match(/^1\.([A-Za-z0-9_-]{43})\.([A-Za-z0-9_-]*)$/)
const decode = text => Uint8Array.from(atob(text.replace(/-/g, '+').replace(/_/g, '/')), c => c.charCodeAt(0))
history.replaceState(null, '', '/')
let secret, saved = false, revision = 0, credentials = 0, timer, hideTimer, pushing = false
const invalid = message => { $('error').textContent = message }
function status(message, failed = false) {
  $('status').textContent = message
  $('status').toggleAttribute('data-failed', failed)
}
function hide() {
  clearTimeout(hideTimer)
  full.hidden = true
  full.textContent = ''
  $('reveal').textContent = '显示'
  $('reveal').setAttribute('aria-expanded', 'false')
}
function show(value) {
  hide()
  full.textContent = value
  full.hidden = false
  $('reveal').textContent = '隐藏'
  $('reveal').setAttribute('aria-expanded', 'true')
  hideTimer = setTimeout(hide, 30000)
}
function lock() {
  ++revision
  ++credentials
  clearTimeout(timer)
  hide()
  input.value = ''
  secret?.fill(0)
  secret = null
  for (const field of document.querySelector('form').elements) field.disabled = true
}
function populate(models) {
  list.replaceChildren(new Option('选择模型',''))
  for (const model of models) list.add(new Option(model, model))
  list.disabled = !models.length
}
function changed() {
  ++revision
  ++credentials
  clearTimeout(timer)
  hide()
  invalid('')
  $('test').disabled = false
  populate([])
  input.placeholder = saved ? '••••••••••••' : '在此粘贴 API Key'
  input.required = !saved
  status('填写地址和密钥后自动获取模型')
  if ($('endpoint').value.trim() && (saved || input.value.trim())) {
    timer = setTimeout(() => request('models'), 1000)
  } else {
    timer = null
  }
}
try {
  if (!token) throw new Error()
  secret = decode(token[1])
  if (token[2]) {
    const defaults = JSON.parse(new TextDecoder().decode(decode(token[2])))
    fields.forEach((field, i) => field.value = defaults[i])
    saved = defaults[3] === true
  }
  token.fill('')
  for (const id of ['send','test','reveal']) $(id).disabled = false
  changed()
} catch {
  lock()
  invalid('配对信息已失效，请重新扫描电视上的二维码。')
}
$('endpoint').oninput = () => {
  saved = false
  input.value = ''
  changed()
}
input.oninput = changed
window.addEventListener('pagehide', lock)
document.addEventListener('keydown', event => {
  if (event.key === 'Escape' && !full.hidden) {
    hide()
    $('reveal').focus()
  }
})
document.addEventListener('visibilitychange', () => { if (document.hidden) hide() })
$('model').oninput = () => {
  invalid('')
  if (list.options.length > 1) status('可选择列表中的模型，也可手动输入')
  else status('可手动输入模型 ID 后测试连接')
}
list.onchange = () => {
  if (list.value) {
    $('model').value = list.value
    list.selectedIndex = 0
    $('model').oninput()
  }
}
$('reveal').onclick = () => {
  if (!full.hidden) return hide()
  if (input.value) show(input.value)
  else if (saved) request('reveal')
  else invalid('请先输入 API Key。')
}
$('test').onclick = () => request($('model').value.trim() ? 'test' : 'models')
document.querySelector('form').onsubmit = event => {
  event.preventDefault()
  request('push')
}

async function request(op) {
  if (!secret || pushing) return
  const push = op === 'push', test = op === 'test', reveal = op === 'reveal'
  const [name,url,model] = fields.map(field => field.value.trim())
  const value = input.value.trim()
  if ((push && !name) || ((test || push) && (!model || /\s/.test(model))))
    return invalid('请填写名称和准确的模型 ID。')
  let endpoint
  try {
    endpoint = new URL(url)
    if (!/^https:\/\/[!-~]+$/i.test(url) || /[?#%\\]/.test(url) || endpoint.username || endpoint.password)
      throw new Error()
  } catch {
    return invalid('请填写不含账号、参数或片段的 HTTPS 地址。')
  }
  if (!saved && !value) return invalid('请填写 API Key。')
  if (value && !/^[!-~]{1,512}$/.test(value)) return invalid('请检查 API Key，不能含空格或换行。')
  if (test && !confirm('向 ' + endpoint.host + ' 的 ' + model + ' 发送一条简短测试请求？可能产生少量费用。')) return
  // Preserve the automatic lookup even when an explicit check is requested immediately.
  if (timer && (test || reveal)) request('models')
  clearTimeout(timer)
  timer = null
  const version = credentials
  const ticket = ++revision
  if (test) $('test').disabled = true
  const code = String(crypto.getRandomValues(new Uint32Array(1))[0] % 1000000).padStart(6,'0')
  const payload = [[push ? name : '连接检测',url,(test || push) ? model : 'inventory'],code,value]
  if (!push) payload.push(op)
  invalid('')
  if (push) {
    pushing = true
    hide()
    for (const field of document.querySelector('form').elements) field.disabled = true
    $('send').textContent = '正在推送…'
  } else if (reveal) {
    status('请在电视上核对确认码 ' + code + '，并允许显示')
  } else status(test ? '正在通过电视测试模型…' : '正在通过电视获取模型列表…')
  const plain = new TextEncoder().encode(JSON.stringify(payload))
  const abort = new AbortController()
  const timeout = setTimeout(() => abort.abort(), reveal ? 40000 : 24000)
  try {
    const iv = crypto.getRandomValues(new Uint8Array(12))
    const encrypted = gcm(secret,iv).encrypt(plain)
    const body = new Uint8Array(iv.length + encrypted.length)
    body.set(iv)
    body.set(encrypted,iv.length)
    const result = await fetch(push ? '/push' : '/check', {
      method:'POST', body, headers:{'Content-Type':'application/octet-stream'},
      mode:'same-origin', cache:'no-store', credentials:'omit', redirect:'error', signal:abort.signal
    })
    if (version !== credentials || (ticket !== revision && op !== 'models')) return
    if (push) {
      if (result.status !== 202) throw new Error()
      $('edit').hidden = true
      $('sent').hidden = false
      $('code').textContent = code
      $('name').textContent = [name,endpoint.host,model].join('  ·  ')
      lock()
      $('sentTitle').focus()
      return
    }
    if (result.status !== 200) throw new Error()
    const bytes = new Uint8Array(await result.arrayBuffer())
    if (version !== credentials || pushing) return
    const clear = gcm(secret,bytes.slice(0,12),iv).decrypt(bytes.slice(12))
    const data = JSON.parse(new TextDecoder().decode(clear))
    clear.fill(0)
    if (op === 'models') populate(data.models)
    if (ticket !== revision) return
    if (reveal && data.ok) {
      if (!document.hidden) show(data.value)
      status('密钥将在 30 秒后自动隐藏')
    } else {
      if (test && model !== $('model').value.trim()) return status('模型已更改，请重新测试')
      status(data.message, !data.ok)
    }
  } catch {
    if (ticket !== revision) return
    if (push) {
      $('send').textContent = '请重新扫码'
      invalid('推送未确认。请检查配置及局域网连接，并重新生成二维码。')
      lock()
    } else status('请求失败，请检查电视连接或重新扫码。', true)
  } finally {
    if (test && version === credentials && !pushing) $('test').disabled = false
    clearTimeout(timeout)
    plain.fill(0)
  }
}
