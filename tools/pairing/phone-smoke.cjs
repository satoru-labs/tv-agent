// Exercise the APK's actual offline page against a disposable emulator. No real provider calls.
const assert = require('node:assert/strict')
const { execFileSync, execFile } = require('node:child_process')
const { promisify } = require('node:util')
const { setTimeout: pause } = require('node:timers/promises')
const { chromium } = require('playwright-core')
const { PNG } = require('pngjs')
const jsqr = require('jsqr')

const serial = process.argv[2]
const pkg = 'labs.satoru.tvagent'
const adb = (args, input) => execFileSync('adb', ['-s', serial, ...args], {
  input, maxBuffer: 4000000, timeout: 8000, stdio: ['pipe', 'pipe', 'ignore']
})

async function readPairingLink(round) {
  for (let i = 0; i < 90; i++) {
    let image
    try {
      image = PNG.sync.read(adb(['exec-out', 'run-as', pkg, 'cat', 'cache/pair' + round + '.png']))
    } catch {
      await pause(500)
      continue
    }
    const qr = jsqr(new Uint8ClampedArray(image.data), image.width, image.height)
    if (!qr) {
      await pause(500)
      continue
    }
    const url = new URL(qr.data)
    assert.equal(url.protocol, 'http:')
    assert.match(url.hostname, /^10\.0\.2\.1[56]$/)
    assert.match(url.port, /^\d+$/)
    return url
  }
  throw Error('Timed out waiting for a test QR code')
}

// Keep the original origin and use the emulator's own network namespace.
async function proxy(route, url) {
  const req = route.request()
  const target = new URL(req.url())
  if (target.origin !== url.origin || target.hash || !['/', '/app.js', '/gcm.js', '/check', '/push'].includes(target.pathname)) {
    return route.abort()
  }
  const body = req.postDataBuffer() || Buffer.alloc(0)
  assert(!body.includes('sk-' + 'c'.repeat(32)))
  const headers = [req.method() + ' ' + target.pathname + ' HTTP/1.1', 'Host: ' + url.host, 'Connection: close']
  if (body.length) {
    headers.push('Origin: ' + req.headers().origin, 'Content-Type: ' + req.headers()['content-type'],
      'Content-Length: ' + body.length)
  }
  const bytes = Buffer.concat([Buffer.from(headers.join('\r\n') + '\r\n\r\n'), body])
  const reply = adb(['shell', '-T', 'toybox', 'nc', '-w', '4', url.hostname, url.port], bytes)
  const end = reply.indexOf('\r\n\r\n')
  assert(end > 0)
  const lines = reply.subarray(0, end).toString().split('\r\n')
  const status = Number(lines.shift().split(' ')[1])
  const fields = lines.map(line => [line.slice(0, line.indexOf(':')), line.slice(line.indexOf(':') + 2)])
  await route.fulfill({ status, headers: Object.fromEntries(fields), body: reply.subarray(end + 4) })
}

async function exercise(browser, round) {
  const url = await readPairingLink(round)
  const page = await browser.newPage({ viewport: { width: 393, height: 852 }, isMobile: true, hasTouch: true })
  page.setDefaultTimeout(6500)
  await page.route('**/*', route => proxy(route, url))
  page.on('dialog', dialog => dialog.accept())
  await page.goto(url.href)
  if (round === 2) await page.click('#reveal')
  const listed = () => page.waitForFunction(() => document.querySelector('#models').options.length === 3)
  await listed()
  assert.equal(await page.inputValue('#key'), '')
  if (round === 1) {
    await page.click('#reveal')
    await page.waitForFunction(() => document.querySelector('#status').textContent.includes('未授权'))
    assert.equal(await page.innerText('#full'), '')
  } else {
    await page.waitForSelector('#full:visible')
    assert.equal(await page.innerText('#full'), 'a'.repeat(32) + '.' + 'b'.repeat(16))
    await page.click('#reveal')
  }
  await page.fill('#provider', '家庭模型')
  await page.fill('#endpoint', 'https://example.test/v1')
  await page.fill('#model', 'family/flash-7')
  await page.fill('#key', 'invalid format')
  await page.click('#send')
  assert(await page.innerText('#error'))
  await page.fill('#key', 'sk-' + 'c'.repeat(32))
  await listed()
  await page.selectOption('#models', 'sample-chat')
  assert.equal(await page.inputValue('#model'), 'sample-chat')
  await page.fill('#model', 'family/flash-7')
  await page.click('#test')
  await page.waitForFunction(() => document.querySelector('#status').textContent.includes('连接成功'))
  await page.click('#send')
  await page.waitForSelector('#sent:visible')
  assert.match(await page.innerText('#code'), /^\d{6}$/)
  await page.close()
  console.log('Phone pairing round', round, 'passed')
}

async function main() {
  assert.match(serial || '', /^emulator-\d+$/)
  assert.equal(adb(['shell', 'getprop', 'ro.kernel.qemu']).toString().trim(), '1')
  const browser = await chromium.launch({ executablePath: process.env.CHROME_BIN })
  try {
    const runner = promisify(execFile)('adb', ['-s', serial, 'shell', 'am', 'instrument', '-w',
      '-e', 'settings', 'true', '-e', 'push', 'true', pkg + '.test/' + pkg + '.VoiceSmoke'], { timeout: 120000 })
    const verify = runner.then(({ stdout }) => {
      console.log(stdout.trim())
      assert.match(stdout, /result=PASS/)
      assert.match(stdout, /isolation=PASS/)
    })
    await Promise.all([verify, exercise(browser, 1).then(() => exercise(browser, 2))])
  } finally {
    await browser.close()
  }
}

main().catch(error => {
  // Don't print a URL containing the pairing secret.
  console.error(error.name, error.message.split('\n')[0].split('http')[0])
  process.exitCode = 1
})
