import test from 'node:test'
import assert from 'node:assert/strict'
import net from 'node:net'
import {once} from 'node:events'
import {randomBytes, webcrypto} from 'node:crypto'
import {mkdtempSync,readFileSync,rmSync} from 'node:fs'
import {tmpdir} from 'node:os'
import {join} from 'node:path'
import {service,scan} from './server.mjs'
const key=()=>randomBytes(32).toString('base64')
const env={STORE_KEY:key(),ADMIN_KEY:key(),APP_KEY:key(),DB:':memory:'}
async function start(t,scanner,config=env) {
  const {server,purge}=service(config,scanner)
  server.listen(0,'127.0.0.1'); await once(server,'listening')
  t.after(()=>new Promise(resolve=>server.close(resolve)))
  const base='http://127.0.0.1:'+server.address().port
  return {purge,request:(url,method='GET',body,auth=true)=>fetch(base+url,{method,headers:{'Content-Type':'application/json',Authorization:auth?'Bearer '+env.ADMIN_KEY:''},body:JSON.stringify(body)})}
}
test('independent keys required',()=>assert.throws(()=>service({...env,APP_KEY:env.STORE_KEY})))
test('encrypted storage and delivery, platform, build, time and disable',async t=>{
  const dir=mkdtempSync(join(tmpdir(),'campus-')), DB=join(dir,'test.db')
  const {request}=await start(t,undefined,{...env,DB}); t.after(()=>rmSync(dir,{recursive:true,force:true}))
  const route='/notice?platform=ios&version=22235', admin='/manage/config'
  const p={enabled:true,platform:'ios',min:22235,max:22240,start:0,until:Math.floor(Date.now()/1000)+3600,frequency:'daily',title:'学校公告',body:'考试安排-UNIQUE_MARKER',button:'查看',link:'https://example.org/'}
  assert.equal((await request(admin,'PUT',p,false)).status,401)
  assert.equal((await request(admin,'PUT',{...p,link:'http://example.org'})).status,400)
  await request(admin,'PUT',{...p,start:p.until-100}); assert.equal((await request(route)).status,204)
  const saved=await (await request(admin,'PUT',p)).json()
  assert(!readFileSync(DB).includes(Buffer.from(p.body)))
  assert.equal((await request(route.replace('ios','android'))).status,204)
  assert.equal((await request(route.replace('22235','22234'))).status,204)
  const data=Buffer.from(await (await request(route)).arrayBuffer())
  const client=await webcrypto.subtle.importKey('raw',Buffer.from(env.APP_KEY,'base64'),'AES-GCM',false,['decrypt'])
  const decrypt=()=>webcrypto.subtle.decrypt({name:'AES-GCM',iv:data.subarray(0,12)},client,data.subarray(12))
  assert.deepEqual(JSON.parse(Buffer.from(await decrypt())),saved.notice)
  data[14]^=1; await assert.rejects(decrypt())
  await request(admin,'PUT',{enabled:false}); assert.equal((await request(route)).status,204)
})
test('explicit consent, scan each item, review original text, purge exactly at 7 days',async t=>{
  const scanned=[]; const {request,purge}=await start(t,async b=>scanned.push(b))
  const image='iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII='
  const body={consent:true,description:'问题',log:'test@example.org\r\n明文 123',image}
  const submit=x=>request('/reports','POST',x,false)
  assert.equal((await submit({...body,consent:false})).status,400)
  assert.equal((await submit({...body,log:'EICAR-STANDARD-ANTIVIRUS-TEST-FILE'})).status,422)
  assert.equal((await submit({...body,image:'AAAA'})).status,422)
  const before=Math.floor(Date.now()/1000), r=await (await submit(body)).json()
  assert.equal(scanned.length,3); assert.equal(scanned[1].toString(),body.log)
  const path='/manage/reports/'+r.id
  assert.equal((await request(path,'GET',undefined,false)).status,401)
  const detail=await (await request(path,'PATCH',{state:'处理中'})).json()
  assert.equal(detail.state,'处理中'); assert.equal(detail.log,body.log); assert.equal(detail.image,image)
  assert(r.expires>=before+604800 && r.expires<=Math.floor(Date.now()/1000)+604800)
  assert.equal(purge(r.expires-1).changes,0); assert.equal(purge(r.expires).changes,1)
  assert.equal((await request(path)).status,404)
})
test('ClamAV stream framing, positive, negative and unavailable, fail closed',async t=>{
  const replies=['stream: OK\0','stream: Unsafe FOUND\0','stream: ERROR\0']
  const daemon=net.createServer(s=>{
    let b=Buffer.alloc(0)
    s.on('data',d=>{
      b=Buffer.concat([b,d]); if(b.length<23) return
      assert.equal(b.subarray(0,10).toString(),'zINSTREAM\0'); assert.equal(b.readUInt32BE(10),5); assert.equal(b.subarray(14,19).toString(),'hello'); assert.equal(b.readUInt32BE(19),0)
      s.end(replies.shift())
    })
  })
  daemon.listen(0,'127.0.0.1'); await once(daemon,'listening')
  const port=daemon.address().port
  const {request}=await start(t,b=>scan(b,port))
  const submit=async()=> (await request('/reports','POST',{description:'hello',consent:true})).status
  assert.equal(await submit(),201); assert.equal(await submit(),422); assert.equal(await submit(),503)
  daemon.close(); assert.equal(await submit(),503)
  assert.equal((await (await request('/manage/reports')).json()).length,1)
})
