// Run with node tests/cx-study.cjs. No accounts or network required.
const assert = require("node:assert/strict");
const fs = require("node:fs");
const vm = require("node:vm");
function script(name) {
  const raw = fs.readFileSync("ios/ShangmaoAssistant/Sources/"+name+".txt","utf8");
  assert.equal(fs.readFileSync("android/app/src/main/assets/"+name+".txt","utf8"),raw);
  return new vm.Script(raw);
}
const list = script("cx-list"), chapters = script("cx-chapters");
function parse(response, origin="https://mooc1-api.chaoxing.com") {
  return list.runInNewContext({URL, location:{origin,pathname:"/mycourse/backclazzdata"},
    document:{body:{innerText:JSON.stringify(response)}}});
}
assert.equal(parse({result:0}),null);
assert.equal(parse({channelList:[]},"https://example.org"),null);
assert.equal(parse({result:1,channelList:[]}).length,0);
assert.equal(parse({channelList:[{}]}),null);
const item = {id:42,name:"示例课",teacherfactor:"教师",jobCount:4,jobFinishCount:0,
  courseSquareUrl:"https://mooc1.chaoxing.com/mycourse/studentstudy?classId=2"};
const group = (id,...data) => ({content:{id,course:{data}}});
const rows = parse({channelList:[group(10,item,item),group(11,{...item,jobFinishCount:4}),
  group(12,{...item,jobFinishCount:5,courseSquareUrl:"https://chaoxing.com.example.org"}),
  group(13,{id:12,name:"未返回进度",courseUrl:"javascript:alert(1)"})]});
assert.equal(rows.length,4);
assert.equal(rows[0].url,item.courseSquareUrl);
assert.equal(rows[0].progress.done,0);
assert.equal(rows[1].progress.done,4);
assert.equal(rows[2].progress,null);
assert.equal(rows[3].progress,null);
assert.equal(rows[2].url,"https://v8.chaoxing.com/");
assert.equal(rows[3].url,"https://v8.chaoxing.com/");
function summary(labels) {
  return chapters.runInNewContext({location:{protocol:"https:",hostname:"mooc1.chaoxing.com"},
    document:{querySelectorAll:()=>labels.map((textContent,i)=>({id:"cur"+i,querySelector:()=>({textContent})}))}});
}
assert.equal(summary(["已完成","未完成","待解锁","其他"]),"已识别章节  1 / 3 已完成 · 1 待解锁");
assert.equal(summary([]),null);
console.log("Chaoxing course, origin, session, link, progress and chapter checks passed");

const nav=fs.readFileSync("ios/ShangmaoAssistant/Sources/cx-menu.txt","utf8");
assert.equal(nav,fs.readFileSync("android/app/src/main/assets/cx-menu.txt","utf8"));
function lookup(mode,links,host="mooc1.chaoxing.com"){
  return vm.runInNewContext(nav.replace("__MODE__",JSON.stringify(mode)),{URL,
    location:{hostname:host,protocol:"https:",href:"https://"+host+"/course"},
    window:{getSelection:()=>"  题目与选项  "},
    document:{querySelectorAll:()=>links.map(([textContent,href])=>({textContent,getAttribute:()=>href}))}});
}
for(const [item,label] of [["刷课","章节"],["作业","作业"],["考试","我的考试"],["签到","课堂活动"]]){
  assert.equal(lookup(item,[[label,"/list"]]),"https://mooc1.chaoxing.com/list");
}
assert.equal(lookup("签到",[["签到","/sign"]]),"");
assert.equal(lookup("考试",[["考试","javascript:submit()"],["考试","https://chaoxing.com.fake/exam"]]),"");
assert.equal(lookup("selection",[],"example.org"),"");
assert.equal(lookup("selection",[]),"题目与选项");
console.log("Chaoxing module and selection tests passed");
