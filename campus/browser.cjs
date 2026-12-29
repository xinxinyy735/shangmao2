// Run on Windows with playwright and Edge. Uses only a temporary, in-memory database.
const {chromium}=require('playwright'), {randomBytes}=require('crypto'), assert=require('node:assert/strict');
(async()=>{
  const {service,scan}=await import('./server.mjs')
  const key=()=>randomBytes(32).toString('base64'), ADMIN_KEY=key(), APP_KEY=key()
  const {server}=service({DB:':memory:',SIGNATURES:process.env.SIGNATURES || require('node:path').join(__dirname,'signatures.bin'),ADMIN_KEY,STORE_KEY:key(),APP_KEY},process.env.REAL_CLAM==='1'?scan:async()=>{})
  await new Promise(resolve=>server.listen(0,'127.0.0.1',resolve))
  let browser
  try {
    browser=await chromium.launch({channel:'msedge',headless:true})
    const base='http://127.0.0.1:'+server.address().port
    const page=await browser.newPage({viewport:{width:360,height:780}})
    page.setDefaultTimeout(4500)
    const errors=[]; let uploads=0
    page.on('pageerror',e=>errors.push(e.message)); page.on('request',r=>{ if (r.url()===base+'/reports') uploads++ })
    const fit=async()=>assert(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth))
    await page.goto(base+'/feedback'); await fit()
    await page.fill('textarea','反馈测试'); await page.check('[name=consent]')
    const file=log=>page.setInputFiles('[name=log]',{name:'example.log',mimeType:'text/plain',buffer:Buffer.from(log)})
    await file('EICAR-STANDARD-ANTIVIRUS-TEST-FILE'); await page.waitForSelector('#status:has-text("拦截")')
    await page.check('[name=consent]'); await page.click('button'); assert.equal(uploads,0)
    const signature=await page.evaluate(async()=>{
      const {localScan}=await import('/local.mjs')
      const text='X5O!P%@AP[4\\PZX54(P^)7CC)7}$EICAR-STANDARD-ANTIVIRUS-TEST-FILE!$H+H*'
      try { await localScan([new TextEncoder().encode(text)]); return 'miss' } catch(e) { return e.message }
    })
    assert.match(signature,/命中已知病毒文件指纹/)
    if(process.env.REAL_CLAM==='1') {
      const sample='X5O!P%@AP[4\\PZX54(P^)7CC)7}$EICAR-STANDARD-ANTIVIRUS-TEST-FILE!$H+H*'
      await assert.rejects(scan(Buffer.from(sample)),e=>e.status===422)
      console.log('PASS ClamAV test signature, both local and server')
    }
    await file('TEST@example.org <b>原始日志</b>'); await page.check('[name=consent]')
    await page.click('button'); await page.waitForSelector('#receipt'); assert.equal(uploads,1)
    await page.goto(base+'/admin'); await page.fill('[name=key]',ADMIN_KEY); await page.click('#login button'); await page.waitForSelector('#notice'); await fit()
    const checkCode=async()=>assert.ok(await page.inputValue('#code')===base+'#'+APP_KEY,'connection code should survive the notice form reset')
    await page.click('#notice summary')
    await checkCode()
    await page.fill('[name=title]','校园公告'); await page.fill('textarea','内容'); await page.click('#notice button:not([type])'); await page.waitForSelector('#status:has-text("已发布")')
    await checkCode()
    await page.click('#stop'); await page.waitForSelector('#status:has-text("已停用")')
    await checkCode()
    await page.click('#audit'); await page.click('#list button'); await page.waitForSelector('#detail'); await fit()
    assert.equal(await page.textContent('#log'),'TEST@example.org <b>原始日志</b>'); assert.equal(await page.locator('#log b').count(),0)
    await page.selectOption('#state','已解决'); await page.click('#save'); await page.waitForSelector('#list button:has-text("已解决")')
    await page.click('#logout'); await page.waitForSelector('#login'); assert.equal(await page.inputValue('#code'),''); assert.deepEqual(errors,[])
    console.log('PASS 360px: blocked before upload, submit, connection code after login/publish/stop, original log, review, logout')
  } finally { await browser?.close(); server.close() }
})().catch(e=>{console.error(e);process.exitCode=1})
