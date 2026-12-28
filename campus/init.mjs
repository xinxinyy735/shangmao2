import {randomBytes} from 'node:crypto'
import {writeFileSync} from 'node:fs'
const config=['STORE_KEY','ADMIN_KEY','APP_KEY'].map(name=>name+'='+randomBytes(32).toString('base64')).join('\n')
writeFileSync('.env',config+'\n',{flag:'wx',mode:0o600})
console.log('已生成 .env，请妥善保管。只有 ADMIN_KEY 用于控制台登录。')
