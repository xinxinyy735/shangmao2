import http from 'node:http'
import net from 'node:net'
import { DatabaseSync } from 'node:sqlite'
import { randomBytes, randomUUID, createCipheriv, createDecipheriv, timingSafeEqual } from 'node:crypto'
import { readFileSync, statSync, createReadStream } from 'node:fs'
import { inspect, checkImage } from './public/check.mjs'

const fail = (status,message) => { throw Object.assign(Error(message),{status}) }
const ttl = 7*86400
const now = () => Math.floor(Date.now()/1000)
function seal(key,object) {
  const iv = randomBytes(12), c = createCipheriv('aes-256-gcm',key,iv)
  return Buffer.concat([iv,c.update(JSON.stringify(object)),c.final(),c.getAuthTag()])
}
function unseal(key,b) {
  const c = createDecipheriv('aes-256-gcm',key,b.slice(0,12))
  c.setAuthTag(b.slice(-16))
  return JSON.parse(Buffer.concat([c.update(b.slice(12,-16)),c.final()]).toString())
}
export function scan(bytes,port=Number(process.env.CLAM_PORT || 3310)) {
  return new Promise((resolve,reject)=>{
    const s = net.createConnection({host:process.env.CLAM_HOST || '127.0.0.1',port})
    let reply = ''
    const stop = (status=503) => {
      s.destroy()
      reject(Object.assign(Error(status===422?'查毒未通过，未保存':'查毒服务不可用，未保存'),{status}))
    }
    s.setTimeout(12000,()=>stop())
    s.on('error',()=>stop()).on('end',()=>stop()).on('data',chunk=>{
      reply += chunk.toString()
      if (reply.length>2048) return stop()
      if (!reply.includes('\0')) return
      if (reply === 'stream: OK\0') { s.destroy(); resolve() }
      else stop(reply.endsWith(' FOUND\0') ? 422 : 503)
    })
    s.on('connect',()=>{
      s.write('zINSTREAM\0')
      for (let i=0;i<bytes.length;i+=65536) {
        const b = bytes.subarray(i,i+65536), len = Buffer.alloc(4)
        len.writeUInt32BE(b.length); s.write(len); s.write(b)
      }
      s.write(Buffer.alloc(4))
    })
  })
}
async function parse(req,max) {
  if (req.headers['content-type'] !== 'application/json') fail(415,'需要 JSON')
  const chunks = []; let n = 0
  for await (const b of req) {
    if ((n+=b.length)>max) fail(413,'上传内容过大')
    chunks.push(b)
  }
  try {
    const value = JSON.parse(Buffer.concat(chunks).toString())
    if (value && typeof value==='object' && !Array.isArray(value)) return value
  } catch {}
  fail(400,'请求格式错误')
}
function notice(p) {
  if (p.enabled===false) return null
  if (p.enabled!==true || typeof p.title!=='string' || !p.title.trim() || p.title.length>80 ||
      typeof p.body!=='string' || !p.body.trim() || p.body.length>2000 ||
      !['once','daily'].includes(p.frequency) || !['all','android','ios'].includes(p.platform) ||
      ![p.min,p.max,p.start,p.until].every(v=>Number.isSafeInteger(v)&&v>=0) || p.max<p.min || p.start>=p.until || p.until<=now() ||
      typeof p.button!=='string' || p.button.length>20 || typeof p.link!=='string' || p.link.length>1000) fail(400,'请检查公告内容、版本范围和有效期')
  if (p.link) {
    const u = URL.parse(p.link)
    if (!u || u.protocol!=='https:' || u.username || u.password || !p.button.trim()) fail(400,'请填写 HTTPS 链接和按钮文字')
    p.link = u.href
  }
  const {title,body,button,link,platform,min,max,start,until,frequency} = p
  return {id:randomUUID(),title,body,button,link,platform,min,max,start,until,frequency}
}
export function service(env=process.env,scanner=scan) {
  const [master,client,admin] = ['STORE_KEY','APP_KEY','ADMIN_KEY'].map(k=>{
    const b = Buffer.from(env[k] || '','base64')
    if (b.length!==32) throw Error(k+' requires 32 random bytes in base64')
    return b
  })
  if (master.equals(client)||admin.equals(client)||admin.equals(master)) throw Error('须分别生成三个密钥')
  const db = new DatabaseSync(env.DB || 'campus.sqlite')
  db.exec('PRAGMA secure_delete=ON; PRAGMA journal_mode=DELETE; CREATE TABLE IF NOT EXISTS config(id INTEGER PRIMARY KEY, data BLOB); CREATE TABLE IF NOT EXISTS reports(id TEXT PRIMARY KEY, expires INTEGER, state TEXT, data BLOB); CREATE INDEX IF NOT EXISTS expiry ON reports(expires)')
  const read = () => { const r=db.prepare('SELECT data FROM config WHERE id=1').get(); return r ? unseal(master,r.data) : null }
  const purge = (at=now())=>db.prepare('DELETE FROM reports WHERE expires<=?').run(at)
  purge(); read()
  const limits = new Map()
  const timer = setInterval(()=>{purge(); for(const [k,v] of limits) if(v.until<=now()) limits.delete(k)},60000)
  const files = {'/md5.mjs':'md5.mjs','/local.mjs':'local.mjs','/admin':'admin.html','/feedback':'feedback.html','/':'feedback.html','/app.mjs':'app.mjs','/check.mjs':'check.mjs','/style.css':'style.css'}
  let processing = 0
  const server = http.createServer({requestTimeout:30000},async(req,res)=>{
    res.setHeader('Cache-Control','no-store')
    res.setHeader('Referrer-Policy','no-referrer')
    res.setHeader('X-Content-Type-Options','nosniff')
    res.setHeader('Content-Security-Policy',"default-src 'self'; img-src data:; frame-ancestors 'none'; base-uri 'none'; form-action 'none'")
    function send(data,status=200,type='application/json; charset=utf-8') {
      res.writeHead(status,{'Content-Type':type})
      res.end(status===204?undefined:Buffer.isBuffer(data)?data:JSON.stringify(data))
    }
    try {
      const {pathname:path,searchParams:q}=new URL(req.url,'http://localhost')
      const method=req.method
      if(method==='GET' && path==='/signatures') {
        const file=env.SIGNATURES || 'signatures.bin'
        const stat=statSync(file,{throwIfNoEntry:false})
        if(!stat || Date.now()-stat.mtimeMs>72*3600000) fail(503,'本机病毒库暂不可用')
        res.setHeader('Cache-Control','public, max-age=3600')
        res.setHeader('Content-Type','application/octet-stream')
        return createReadStream(file).on('error',()=>res.destroy()).pipe(res)
      }
      if(method==='GET' && Object.hasOwn(files,path)) {
        const f=files[path]
        return send(readFileSync(new URL('./public/'+f,import.meta.url)),200,f.endsWith('.mjs')?'text/javascript':f.endsWith('.css')?'text/css':'text/html; charset=utf-8')
      }
      if(method==='GET' && path==='/notice') {
        const n=read(), v=Number(q.get('version')), p=q.get('platform')
        if(!q.has('version') || !Number.isSafeInteger(v) || !['ios','android'].includes(p)) fail(400,'客户端参数错误')
        if(!n || now()<n.start || now()>=n.until || v<n.min || v>n.max || (n.platform!=='all'&&p!==n.platform)) return send(null,204)
        return send(seal(client,n),200,'application/octet-stream')
      }
      function limit(group,max) {
        const key=group+(env.TRUST_PROXY==='1' && req.headers['x-real-ip'] || req.socket.remoteAddress)
        let r=limits.get(key)
        if(!r || r.until<=now()) { r={until:now()+60,n:0}; limits.set(key,r) }
        if(++r.n>max) fail(429,'请求过于频繁，请稍后再试')
      }
      if(method==='POST' && path==='/reports') {
        limit('upload',6)
        if(processing>=6) fail(503,'服务繁忙，请稍后再试')
        processing++
        try {
          const {description,log='',image='',consent}=await parse(req,4300000)
          if(consent!==true || typeof log!=='string' || typeof image!=='string') fail(400,'请确认上传原文')
          let mime='', bytes
          try {
            inspect(description,6000)
            if(log) inspect(log,524288)
            if(image) {
              bytes=Buffer.from(image,'base64')
              if(bytes.toString('base64')!==image) throw Error('图片格式错误')
              mime=checkImage(bytes)
            }
          } catch(e) { fail(422,e.message) }
          await scanner(Buffer.from(description))
          if(log) await scanner(Buffer.from(log))
          if(bytes) await scanner(bytes)
          const id=randomUUID(), expires=now()+ttl
          db.prepare('INSERT INTO reports VALUES(?,?,?,?)').run(id,expires,'待审查',seal(master,{description,log,image,mime}))
          return send({id,expires},201)
        } finally { processing-- }
      }
      if(!path.startsWith('/manage/')) fail(404,'页面不存在')
      const token=Buffer.from(req.headers.authorization || '')
      const expected=Buffer.from('Bearer '+admin.toString('base64'))
      if(token.length!==expected.length || !timingSafeEqual(token,expected)) {limit('auth',8);fail(401,'管理员密钥不正确')}
      if(path==='/manage/config') {
        if(method==='PUT') {
          const n=notice(await parse(req,24000))
          db.prepare('INSERT OR REPLACE INTO config VALUES(1,?)').run(seal(master,n))
        } else if(method!=='GET') fail(405,'请求方式不支持')
        return send({notice:read(),key:client.toString('base64')})
      }
      purge()
      if(path==='/manage/reports' && method==='GET') return send(db.prepare('SELECT id,expires,state FROM reports WHERE expires>? ORDER BY expires DESC').all(now()))
      const id=path.match(/^\/manage\/reports\/([a-f0-9-]{36})$/)?.[1]
      if(id && method==='PATCH') {
        const {state}=await parse(req,256)
        if(!['待审查','处理中','已解决','已拒绝'].includes(state)) fail(400,'状态错误')
        db.prepare('UPDATE reports SET state=? WHERE id=? AND expires>?').run(state,id,now())
      }
      if(id && ['GET','PATCH'].includes(method)) {
        const r=db.prepare('SELECT * FROM reports WHERE id=? AND expires>?').get(id,now())
        if(r) return send({id,state:r.state,expires:r.expires,...unseal(master,r.data)})
      }
      fail(404,'记录不存在或已过期')
    } catch(e) { send({error:e.status?e.message:'服务错误'},e.status || 500) }
  })
  server.on('close',()=>{ clearInterval(timer); db.close() })
  return {server,purge}
}
if(import.meta.main) service().server.listen(Number(process.env.PORT || 8790),process.env.HOST || '127.0.0.1')
