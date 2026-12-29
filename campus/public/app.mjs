import {localScan} from './local.mjs'
import {inspect, checkImage} from './check.mjs'
const $ = s => document.querySelector(s)
let token = '', current = '', expiry
function status(s='') { $('#status').hidden=!s; $('#status').textContent=s }
function bind(selector,fn,event='click') {
  const el=$(selector)
  if(!el) return
  el.addEventListener(event,async e=>{
    e.preventDefault()
    const btn=e.submitter || el
    if(btn.disabled) return
    btn.disabled=true
    status()
    try { await fn(el) } catch(err) { status(err.message || '操作失败，请重试') }
    finally { btn.disabled=false }
  })
}
async function api(path,method='GET',body) {
  const r=await fetch(path,{method,headers:{'Content-Type':'application/json',...(token?{Authorization:'Bearer '+token}:{})},body:JSON.stringify(body),redirect:'error'})
  const data=await r.json().catch(()=>({error:'服务器响应异常'}))
  if(!r.ok || data.error) throw Error(data.error || '操作失败')
  return data
}
function date(sec) { return new Date(sec*1000).toLocaleString('zh-CN',{hour12:false}) }
async function files(form) {
  const preview=$('#preview'), img=$('#preview img'), text=$('#preview pre')
  preview.hidden=true; img.hidden=true; text.textContent=''
  const l=form.elements.log.files[0], f=form.elements.image.files[0]
  let log='', image=''
  if(l) {
    if(l.size>524288 || !/\.(txt|log)$/i.test(l.name)) throw Error('请选择 512 KB 以内的文本日志')
    log=inspect(new TextDecoder('utf-8',{fatal:true,ignoreBOM:true}).decode(await l.arrayBuffer()),524288)
    text.textContent=log
  }
  if(f) {
    if(f.size>2097152) throw Error('截图超过 2 MB')
    const bytes=new Uint8Array(await f.arrayBuffer()), mime=checkImage(bytes)
    let s=''
    for(let i=0;i<bytes.length;i+=8192) s+=String.fromCharCode(...bytes.subarray(i,i+8192))
    image=btoa(s); img.src='data:'+mime+';base64,'+image
    await img.decode(); img.hidden=false
  }
  preview.hidden=!l && !f
  return {log,image}
}
for(const field of document.querySelectorAll('input[type=file]')) field.onchange=()=>{
  status(); $('#feedback').elements.consent.checked=false
  files($('#feedback')).catch(e=>status(e.message))
}
bind('#feedback',async form=>{
  const description=inspect(form.elements.description.value,6000)
  const body={description,...await files(form),consent:form.elements.consent.checked}
  status('正在本机比对病毒库，首次需下载文件指纹…')
  const parts=[description,body.log].filter(Boolean).map(s=>new TextEncoder().encode(s))
  if(body.image) parts.push(Uint8Array.from(atob(body.image),c=>c.charCodeAt(0)))
  await localScan(parts)
  status('本地初筛通过，等待服务器查毒…')
  const r=await api('/reports','POST',body)
  form.reset(); form.hidden=true; status(); $('#receipt').hidden=false
  $('#receipt p').textContent='编号 '+r.id+'，将于 '+date(r.expires)+' 自动删除。'
},'submit')
function local(sec) { const d=new Date(sec*1000); return new Date(d.getTime()-d.getTimezoneOffset()*60000).toISOString().slice(0,16) }
function populate({notice:n,key}) {
  $('#live').textContent=n?'已配置公告':'尚未发布'
  const form=$('#notice'), now=Math.floor(Date.now()/1000)
  form.reset()
  $('#code').value=location.origin+'#'+key
  for(const [k,v] of Object.entries(n || {start:now,until:now+7*86400})) {
    if(form.elements[k]) form.elements[k].value=['start','until'].includes(k)?local(v):v
  }
}
bind('#login',async form=>{
  token=form.elements.key.value.trim()
  populate(await api('/manage/config')); form.reset(); form.hidden=true; $('#console').hidden=false
},'submit')
bind('#copy',async()=>{ await navigator.clipboard.writeText($('#code').value); status('已复制连接码') })
bind('#logout',()=>location.reload())
bind('#post',()=>{ $('#notice').hidden=false; $('#reports').hidden=true; clearDetail() })
bind('#notice',async form=>{
  const p=Object.fromEntries(new FormData(form)); p.enabled=true
  for(const k of ['start','until']) p[k]=Date.parse(p[k])/1000
  for(const k of ['min','max']) p[k]=Number(p[k])
  populate(await api('/manage/config','PUT',p)); status('已发布，客户端将在前台检查时获取')
},'submit')
bind('#stop',async()=>{ populate(await api('/manage/config','PUT',{enabled:false})); status('公告已停用') })
function clearDetail() {
  clearTimeout(expiry); current=''; $('#detail').hidden=true
  $('#description').textContent=''; $('#log').textContent=''; $('#detail img').removeAttribute('src')
}
async function list() {
  clearDetail(); $('#notice').hidden=true; $('#reports').hidden=false
  const target=$('#list'); target.replaceChildren()
  const rows=await api('/manage/reports')
  if(!rows.length) target.textContent='暂无反馈'
  for(const r of rows) {
    const btn=document.createElement('button')
    btn.textContent=r.state+' · '+date(r.expires-604800)+' · '+r.id.slice(0,8)
    btn.onclick=async()=>{
      status(); clearDetail(); current=r.id
      try {
        const detail=await api('/manage/reports/'+r.id)
        if(current!==r.id) return
        $('#description').textContent=detail.description; $('#log').textContent=detail.log || '未附日志'
        const img=$('#detail img'); img.hidden=!detail.image
        if(detail.image) img.src='data:'+detail.mime+';base64,'+detail.image
        $('#state').value=detail.state; $('#detail').hidden=false; $('#detail').scrollIntoView()
        expiry=setTimeout(clearDetail,Math.max(0,r.expires*1000-Date.now()))
      } catch(e) { status(e.message) }
    }
    target.append(btn)
  }
}
bind('#audit',list)
bind('#save',async()=>{
  await api('/manage/reports/'+current,'PATCH',{state:$('#state').value}); await list(); status('审查状态已更新')
})
window.addEventListener('pageshow',e=>{ if(e.persisted && $('#login')) location.reload() })
