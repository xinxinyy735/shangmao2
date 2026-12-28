// Shared by the browser before upload and by the server before ClamAV.
export function inspect(text, max) {
  if (typeof text !== 'string' || !text.trim() || new TextEncoder().encode(text).length > max)
    throw Error('内容为空或超过大小限制')
  if (/[\x00-\x08\x0b\x0c\x0e-\x1f\ufffd]|EICAR-STANDARD-ANTIVIRUS-TEST-FILE|<script\b|^(?:MZ|#!|%PDF-|\s*@echo off)|powershell(?:\.exe)?\s+-(?:enc|e\s)|\bCreateObject\s*\(/im.test(text))
    throw Error('检测到可疑脚本、病毒测试标记或非文本内容，已拦截')
  return text
}
export function checkImage(bytes) {
  if (bytes.length < 24 || bytes.length > 2097152) throw Error('图片需要小于 2 MB')
  const png = [137,80,78,71,13,10,26,10].every((v,i)=>bytes[i]===v) &&
    [0,0,0,0,73,69,78,68,174,66,96,130].every((v,i)=>bytes[bytes.length-12+i]===v)
  const jpeg = bytes[0]===255 && bytes[1]===216 && bytes[2]===255 && bytes.at(-2)===255 && bytes.at(-1)===217
  if (!(png || jpeg) || /EICAR-STANDARD-ANTIVIRUS-TEST-FILE|<script\b/i.test(new TextDecoder('latin1').decode(bytes)))
    throw Error('仅接受通过初筛的 PNG 或 JPEG 图片')
  return png ? 'image/png' : 'image/jpeg'
}
