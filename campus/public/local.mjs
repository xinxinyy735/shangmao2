import './md5.mjs'
function found(db,offset,count,digest) {
  let low=0, high=count
  while(low<high) {
    const mid=(low+high)>>>1, base=offset+mid*digest.length
    let i=0
    while(i<digest.length && db[base+i]===digest[i]) i++
    if(i===digest.length) return true
    if(db[base+i]<digest[i]) low=mid+1
    else high=mid
  }
  return false
}
export async function localScan(parts) {
  const res=await fetch('/signatures',{redirect:'error'})
  if(!res.ok || !crypto.subtle) throw Error('本地病毒库不可用，请检查 HTTPS 与服务器配置。未上传。')
  const data=await res.arrayBuffer(), db=new Uint8Array(data), view=new DataView(data)
  let offset=0
  for(const [len,alg] of [[16,'MD5'],[20,'SHA-1'],[32,'SHA-256']]) {
    const count=view.getUint32(offset); offset+=4
    if((len===16 && !count) || offset+count*len>data.byteLength) throw Error('本地病毒库不完整，未上传')
    for(const b of parts) {
      const digest=new Uint8Array(len===16?window.md5.arrayBuffer(b):await crypto.subtle.digest(alg,b))
      if(found(db,offset,count,digest)) throw Error('命中已知病毒文件指纹，已在本机拦截')
    }
    offset+=count*len
  }
  if(offset!==data.byteLength) throw Error('本地病毒库格式异常，未上传')
}
