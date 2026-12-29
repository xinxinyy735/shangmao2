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
  return list.runInNewContext({URL, URLSearchParams, location:{origin,pathname:"/mycourse/backclazzdata"},
    document:{body:{innerText:JSON.stringify(response)}}});
}
assert.equal(parse({result:0}),null);
assert.equal(parse({channelList:[]},"https://example.org"),null);
assert.equal(parse({result:1,channelList:[]}).length,0);
assert.equal(parse({channelList:[{}]}),null);
const item = {id:42,name:"示例课",teacherfactor:"教师",jobCount:4,jobFinishCount:0,
  courseSquareUrl:"https://mooc1.chaoxing.com/mycourse/studentstudy?classId=10"};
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
const square = 'https://tsjy.chaoxing.com/plaza/app?courseId=42&classId=10&personId=71&userId=22';
const enrolled = {...item, courseSquareUrl:square};
const sample = {result:1, channelList:[{...group(10,enrolled), cpi:71},
    {content:{...group(11,enrolled).content, cpi:72}}]};
const classes = parse(sample);
assert.equal(classes.length,2);
assert.equal(classes[0].url,'https://mooc2-ans.chaoxing.com/mooc2-ans/mycourse/studentcourse?courseid=42&clazzid=10&cpi=71&ut=s');
assert.equal(classes[0].uid,'22');
assert.equal(classes[1].uid,'');
assert.match(classes[1].url,/clazzid=11&cpi=72&/);
assert.equal(parse({channelList:[group(10,enrolled)]})[0].url,classes[0].url);
assert.equal(parse({channelList:[group(10,{...enrolled,courseSquareUrl:square.replace('42','44')})]})[0].url,'https://v8.chaoxing.com/');
function activities(payload) {
  return list.runInNewContext({URL,URLSearchParams,location:new URL(classes[0].activities),
    document:{body:{textContent:JSON.stringify(payload)}}});
}
assert.equal(activities({result:0}),null);
assert.equal(activities({result:1,data:{}}),null);
assert.equal(activities({result:1,data:{activeList:[]}}).length,0);
const current = activities({result:1,data:{activeList:[
  {id:4,status:1,nameOne:"本节签到",activeType:2}, {id:4,status:1,activeType:2},
  {id:5,status:2,activeType:2}, {id:6,status:1,activeType:4,nameOne:'投票'},
  {activeId:7,status:'1',activeType:'sign'}, {id:'abc',status:1,activeType:2}
]}});
assert.equal(current.length,2);
const launch = new URL(current[0].url);
assert.equal(launch.pathname,'/newsign/preSign');
assert.equal(launch.searchParams.get('classId'),'10');
assert.equal(launch.searchParams.get('courseId'),'42');
assert.equal(launch.searchParams.get('activePrimaryId'),'4');
// The iOS list transport runs the bundled parser in JavaScriptCore, without WebKit DOM globals.
function nativeList(payload, address = 'https://mooc1-api.chaoxing.com/mycourse/backclazzdata') {
  const u = new URL(address);
  return list.runInNewContext({
    smInput:{origin:u.origin,pathname:u.pathname,params:Object.fromEntries(u.searchParams),
             text:typeof payload === 'string' ? payload : JSON.stringify(payload)},
    smParseLink(value) {
      const url = new URL(value);
      if (url.protocol !== 'https:' || !/(^|\.)chaoxing\.com$/.test(url.hostname) ||
          url.username || url.password || url.port) return {};
      return {href:url.href,pathname:url.pathname,params:Object.fromEntries(url.searchParams)};
    }
  });
}
for (const payload of [sample, {channelList:[group(10,enrolled)]},
                       {channelList:[group(10,{...item,courseSquareUrl:square.replace('chaoxing.com','chaoxing.com.demo.org')})]},
                       {channelList:[]}, null, {result:0}, {channelList:[{}]}]) {
  assert.equal(JSON.stringify(nativeList(payload)),JSON.stringify(parse(payload)));
}
const signs = {result:true,activeList:[{activePrimaryId:33,activeType:2,status:1,courseId:'42',classId:10},
    {id:56,activeType:2,status:1,classId:11}]};
assert.equal(JSON.stringify(nativeList(signs,classes[0].activities)),JSON.stringify(activities(signs)));
assert.equal(nativeList(sample,'https://example.org/mycourse/backclazzdata'),null);
assert.equal(nativeList('<html>登录</html>'),null);
assert.equal(nativeList(signs,'https://mobilelearn.chaoxing.com/v2/apis/active/student/activelist'),null);
console.log('Native and browser course/attendance responses agree without a DOM');
// Some class responses only include e.g. classId on the content, or a
// scoped student link. A missing top-level CPI must not disable sign-in.
const compact = parse({result:1,channelList:[{content:{classId:'10',cpi:'71',course:{data:[{id:42,name:'简版'}]}}}]});
assert.equal(compact[0].activities,classes[0].activities);
assert.equal(compact[0].classHome,classes[0].classHome);
assert.equal(activities({result:true,activeList:[{activePrimaryId:'8',status:'1',activeType:'2'}]}).length,1);
assert.equal(activities({result:1,data:{activeList:[
  {id:10,status:1,name:'签到',activeType:2,courseId:99},
  {id:11,status:1,name:'签到',activeType:2,classId:98},
  {id:12,status:1,name:'签到',activeType:2,courseId:42,clazzId:10}
]}}).length,1);
assert.equal(activities({result:1,data:{activeList:[{id:99,status:1,activeType:2,courseId:777}]}}),null);
assert.equal(activities({result:1,data:{activeList:[{id:5,status:3,activeType:2}]}}).length,0);
assert.equal(activities({result:1,data:{activeList:[{activeType:2,status:1,name:"签到"}]}}),null);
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
assert.equal(lookup("签到",[["活动","/v2/apis/active/student/activelist"]]),"");
assert.equal(lookup("刷课",[["章节","/plaza/app"]]),"");
assert.equal(lookup("考试",[["考试","javascript:submit()"],["考试","https://chaoxing.com.fake/exam"]]),"");
assert.equal(lookup("selection",[],"example.org"),"");
assert.equal(lookup("selection",[]),"题目与选项");
assert.equal(lookup("question",[],"example.org"),"");
const questionNode={innerText:"",textContent:"下列叙述正确的是？ A. 甲 B. 乙",cloneNode(){return this},querySelectorAll(){return []}};
const questionDoc={querySelectorAll(sel){return sel==="iframe"?[]:sel.includes("TiMu")?[questionNode]:[]},body:{innerText:""}};
const questionScript=vm.runInNewContext(nav.replace("__MODE__",JSON.stringify("question")),{URL,location:{hostname:"mooc1.chaoxing.com",protocol:"https:",href:"https://mooc1.chaoxing.com/mooc2/work/dowork"},window:{getSelection:()=>""},document:questionDoc});
assert.equal(questionScript,"下列叙述正确的是？ A. 甲 B. 乙");
console.log("Assessment question recognition fixture passed");
const menu = (selector)=>vm.runInNewContext(nav.replace("__MODE__",JSON.stringify("刷课")),{
  URL, location:new URL("https://mooc2-ans.chaoxing.com/mooc2-ans/mycourse/studentcourse"),
  document:{querySelector:()=>selector, querySelectorAll:()=>[
    {textContent:" 章 节 ",getAttribute:k=>k==="data-url" ? "/class/chapters" : null}
  ]}
});
assert.equal(menu({}),"chapters");
assert.equal(menu(null),"https://mooc2-ans.chaoxing.com/class/chapters");
assert.equal(list.runInNewContext({URL, URLSearchParams,location:new URL(classes[0].activities),
  document:{body:{textContent:"<html>login</html>"}}}),null);
const wrapped=list.runInNewContext({URL,URLSearchParams,
  location:new URL("https://mooc1-api.chaoxing.com/mycourse/backclazzdata?rss=1&view=json"),
  document:{querySelector:()=>({textContent:JSON.stringify(sample)})}});
assert.equal(wrapped[0].url,classes[0].url);
console.log("Chaoxing enrolled classes, active attendance, module and selection tests passed");

assert.equal(new URL(classes[0].classHome).pathname, '/mooc2-ans/mycourse/stu');
assert.equal(new URL(classes[0].examList).pathname, '/exam-ans/mooc2/exam/exam-list');
const workRoute = vm.runInNewContext(nav.replace("__MODE__",'"作业"'), {
  URL, URLSearchParams, location:new URL(classes[0].classHome),
  document:{querySelectorAll:()=>[],querySelector:()=>({value:'mock+value'})}
});
assert.equal(new URL(workRoute).pathname,'/mooc2/work/list');
assert.equal(new URL(workRoute).searchParams.get('enc'),'mock+value');
assert.equal(new URL(workRoute).searchParams.get('classId'),'10');

// Unlike the chapter frame, an assessment menu can populate its iframe later.
function shell(mode, page, elements, selector) {
  return vm.runInNewContext(nav.replace("__MODE__",JSON.stringify(mode)),{
    URL,URLSearchParams,location:new URL(page),
    document:{querySelectorAll:()=>elements,querySelector:selector}
  });
}
function frame(src) { return {getAttribute:k=>k==="src"?src:null}; }
for(const [mode,tag,address] of [["考试",".ks",classes[0].examList],["作业",".zy",workRoute]]) {
  let clicks=0;
  const tab={click:()=>{ clicks++; }};
  const find=key=>key===tag?tab:null;
  const items=[frame(classes[0].url),frame(address.replace(/(clazzid|classId)=10/,"$1=99"))];
  assert.equal(shell(mode,classes[0].classHome,items,find),"");
  assert.equal(shell(mode,classes[0].classHome,items,find),"");
  assert.equal(clicks,1);
  items.push(frame(address));
  assert.equal(shell(mode,classes[0].classHome,items,find),address);
  assert.equal(shell(mode,address,[],()=>null),"handled");
  assert.equal(shell(mode,address,[],key=>key.includes("posCatalog")?{}:null),"");
  assert.equal(shell(mode,classes[0].url,[frame(classes[0].url)],()=>null),"");
  const legacy={previousElementSibling:{click:()=>{clicks++;}}};
  shell(mode,classes[0].url,[],key=>key===(mode==="考试"?".testTip":".workTip")?legacy:null);
  assert.equal(clicks,2);
}
assert.equal(shell(["考试", classes[0].classHome], classes[0].examList, [],()=>null),"handled");
assert.equal(shell(["考试", classes[0].classHome], classes[0].examList.replace("clazzid=10","clazzid=13"), [],()=>null),"");
assert.equal(shell(["catalog",classes[0].classHome],classes[0].classHome,[frame(classes[0].url)],()=>null),classes[0].url);
assert.equal(shell(["catalog",classes[0].classHome],classes[0].classHome,[frame(classes[1].url)],()=>null),"");
const tasks=script("cx-tasks");
let tapped=0;
const lesson=(id,title,flag)=>{
  const link={isConnected:true,closest:k=> k==="form"?null:link,click:()=>{tapped++;}};
  const row={id:"cur"+id,textContent:title,closest:q=>q.includes("[id^=")?row:null,getAttribute:()=>null,
    querySelector:k=>k.startsWith("a.clicktitle")?link:null,
    querySelectorAll:()=>[{textContent:flag,getAttribute:()=>null}]};
  return row;
};
const a1=lesson(1,"视频讲解","已完成"), a2=lesson(2,"章节测试","未解锁"),a3=lesson(3,"导论","未学");
const page={URL,window:{},location:new URL(classes[0].url),
  document:{querySelectorAll:q=>q==="iframe"?[]:[a1,a1,a2,a3]}};
const titles=tasks.runInNewContext(page);
assert.equal(titles.length,3);
assert.equal(titles[0].state,"已完成");
assert.equal(titles[0].tags[0],0);
assert.equal(titles[1].tags[0],1);
assert.equal(titles[2].tags[0],6);
assert.equal(tapped,0);
assert.equal(page.window.smOpenChapter(1),false);
assert.equal(page.window.smOpenChapter(0),true);
assert.equal(tapped,1);
const legacyHeading=lesson(4,"旧版课件","未完成");
legacyHeading.querySelector=()=>null;
legacyHeading.matches=selector=>selector.includes("getTeacherAjax");
legacyHeading.click=()=>{tapped++};
legacyHeading.isConnected=true;
const oldPage={...page,window:{},document:{querySelectorAll:q=>q==="iframe"?[]:[legacyHeading]}};
assert.equal(tasks.runInNewContext(oldPage)[0].enabled,true);
assert.equal(oldPage.window.smOpenChapter(0),true);
assert.equal(tapped,2);
assert.equal(tasks.runInNewContext({...page,location:new URL("https://chaoxing.com.example.org/")}).length,0);
console.log("Dynamic assessment frame, legacy menus and native chapter picker passed");

// Starting a course must open an eligible lesson, not just display the list.
const order=[];
const coursePage={...page,window:{},document:{querySelectorAll:q=>q==="iframe"?[]:[
  ["视频回顾","已完成"],["视频预告","待解锁"],["文档","未学"],["视频一","未完成"],["视频二","进行中"]
].map(([title,state],i)=>{
  const entry=lesson(i,title,state);
  entry.querySelector("a.clicktitle").click=()=>order.push(title);
  return entry;
})}};
tasks.runInNewContext(coursePage);
const start=coursePage.window.smStartChapter;
assert.equal(typeof start,"function","missing course start action");
assert.equal(start([]),false);
assert.equal(start([1,999,-2]),false);
assert.deepEqual(order,[]);
assert.equal(start([0,1,3,4]),true);
assert.deepEqual(order,["视频一"]);
assert.equal(start([1,2,3,4]),true);
assert.equal(start([0]),true);
assert.deepEqual(order,["视频一","文档","视频回顾"]);
console.log("Study start respects filters, locked lessons, progress and review");

// Once a lesson link is activated, both native clients must expose the
// Chaoxing WebView so chapter content loaded in a child frame is visible.
const androidStudy = fs.readFileSync("android/app/src/main/java/cn/tgu/shangmao2/CxStudyActivity.java", "utf8");
const iosStudy = fs.readFileSync("ios/ShangmaoAssistant/Sources/Features/CxStudyView.swift", "utf8");
const androidLaunch = androidStudy.slice(androidStudy.indexOf('if("true".equals(result)){'));
const iosLaunch = iosStudy.slice(iosStudy.indexOf("if result as? Bool == true {"));
assert.ok(androidLaunch.includes("overview=false") && androidLaunch.includes("showContent()"));
assert.ok(iosLaunch.includes("self.overview = false"));
console.log("Chapter activation reveals the learning page on both platforms");
