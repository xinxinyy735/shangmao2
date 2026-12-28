// Extract full-file hashes only from local, verified ClamAV databases.
import {readFileSync, writeFileSync, renameSync} from 'node:fs'
import {join} from 'node:path'
const [, , dir,output]=process.argv
if(!dir || !output) throw Error('node signatures.mjs unpacked-directory output.bin')
const rows=new Map([[16,[]],[20,[]],[32,[]]])
for(const name of ['daily.hsb','daily.hdb','main.hsb','main.hdb']) {
  for(const line of readFileSync(join(dir,name),'utf8').split('\n')) {
    const [hash,size]=line.split(':')
    if(!rows.has(hash.length/2) || !/^[a-f0-9]+$/i.test(hash) || Number(size)>2097152) continue
    rows.get(hash.length/2).push(Buffer.from(hash,'hex'))
  }
}
const data=[]
for(const [width,values] of rows) {
  const header=Buffer.alloc(4)
  header.writeUInt32BE(values.length)
  console.log(width*8+'-bit:',values.length)
  data.push(header,Buffer.concat(values.sort(Buffer.compare)))
}
if(data[1].length===0) throw Error('empty database')
writeFileSync(output+'.tmp',Buffer.concat(data)); renameSync(output+'.tmp',output)
