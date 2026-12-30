// Offline. Requires playwright-core, WebKit and Chromium (or installed Edge).
// node tests/cx-browser.cjs, from the repository root.
const { chromium, webkit } = require('playwright-core');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const source = name => {
  const ios = fs.readFileSync('ios/ShangmaoAssistant/Sources/cx-'+name+'.txt','utf8');
  assert.equal(ios,fs.readFileSync('android/app/src/main/assets/cx-'+name+'.txt','utf8'));
  return ios;
};
const menu = source('menu').replace('__MODE__','"question"');
const selection = source('menu').replace('__MODE__','"selection"');
const choices = lines => source('choice').replace('__ANSWERS__',()=>JSON.stringify(lines));
const status = source('lesson').replace('__START__','true');
const tasks = source('tasks');
const pair = '【第1题】A\n【第2题】AC';
const exam = `<div>模拟账号（不得传给模型）</div>
<div class="TiMu"><p>1 + 1 等于几？</p>
<label><input type="radio" name="one" onchange="document.getElementById('result').textContent='首题已选二'">A. 二</label>
<label><input type="radio" name="one">B. 三</label>
<div class="analysis">模拟解析</div></div>
<div class="questionBox"><div class="noSplitBx"><p>选择偶数</p>
<label><input type="checkbox" name="two">A. 零</label>
<label><input type="checkbox" name="two">B. 一</label>
<label><input type="checkbox" name="two">C. 四</label></div></div>
<p id="result">尚未选择</p>`;
// These templates use the class shell, a legacy course menu and an inline catalog.
// All requests stay inside the offline route interceptor below.
async function checkRoutes(p, ev, set) {
  const home="https://mooc2-ans.chaoxing.com/mooc2-ans/mycourse/stu?courseid=42&clazzid=10&cpi=71&ut=s";
  const work="https://mooc1.chaoxing.com/mooc-ans/work/getAllWork?courseId=42&classId=10&enc=demo%2Bvalue";
  const exam="https://mooc1.chaoxing.com/exam-ans/mooc2/exam/exam-list?courseId=42&classId=10";
  const find=name=>ev(source('menu').replace('__MODE__',JSON.stringify(name)));
  const results=[];
  async function check(label,fn){
    try{await fn();}catch(e){results.push(label+' '+e.message.slice(0,180));}
  }
  await p.goto(home);
  await check('legacy homework menu',async()=>{
    await set('<div class="navshow"><ul><li><a href="'+work+'">作业</a></li></ul></div>');
    assert.equal(await find('作业'),work);
    assert.equal(await find('考试'),'');
  });
  await check('delayed iframe destination',async()=>{
    await set('<iframe src="about:blank" data-url="'+exam+'"></iframe>');
    assert.equal(await find('考试'),exam);
  });
  await check('nested class shell',async()=>{
    await set('<iframe></iframe>');
    await p.frames()[1].setContent('<button class="zy" onclick="this.dataset.href=\''+work+'\'">作业</button>');
    assert.equal(await find('作业'),'');
    assert.equal(await find('作业'),work);
  });
  await check('menu without class name',async()=>{
    await set('<nav><button type="button" onclick="this.dataset.href=\''+exam+'\'">我的考试</button></nav>');
    await find('考试');
    assert.equal(await find('考试'),exam);
  });
  await check('links must stay in the selected class',async()=>{
    await set('<a href="'+exam+'&classid=99">考试</a>');
    assert.equal(await find('考试'),'');
    await set('<a href="'+exam+'&personId=73">考试</a>');
    assert.equal(await find('考试'),'');
    await set('<form><button class="ks" onclick="this.dataset.href=\''+exam+'\'">考试</button></form>');
    await find('考试');
    assert.equal(await find('考试'),'');
  });
  await check('legacy list can be entered',async()=>{
    await p.goto(work);
    await set('<article>本班作业列表</article>');
    assert.equal(await find('作业'),'handled');
    assert.equal(await find('考试'),'');
  });
  await check('no list over a chapter or an empty body',async()=>{
    await p.goto(exam);
    await set('<h3 id="cur12"><a class="clicktitle">测试课件</a></h3>');
    assert.equal(await find('考试'),'');
    await set('<div id="app"></div>');
    assert.equal(await find('考试'),'');
    await set('<p>该班暂无考试</p>');
    assert.equal(await find('考试'),'handled');
  });
  await check('validate the redirected class and sign page',async()=>{
    await p.goto(exam.replace('classId=10','classId=11'));
    await set('<p>错误班级</p>');
    assert.equal(await find(['考试',home]),'');
    await p.goto(exam);
    await set('<p>本班考试</p>');
    assert.equal(await find(['考试',home]),'handled');
    await p.goto('https://mobilelearn.chaoxing.com/newsign/preSign?activePrimaryId=5');
    await set('<div id="app"></div>');
    assert.equal(await find('page'),'empty');
    await set('<pre>{"result":0,"data":{"secret":"do not show"}}</pre>');
    assert.equal(await find('page'),'json');
    await set('<main><button>现场验证</button></main>');
    assert.equal(await find('page'),'ready');
  });
  await check('recheck subsequent pages without navigating away from them',async()=>{
    const scope = ['作业',home,'opened'];
    await p.goto(work);
    await set('<p>本班作业</p>');
    assert.equal(await find(scope),'list:'+work);
    await p.goto(work.replace('&classId=10',''));
    assert.equal(await find(scope),'');
    await p.goto('https://mooc1.chaoxing.com/mooc2/work/view?workId=1');
    await set('<p>作业详情</p>');
    assert.equal(await find(scope),'handled');
    assert.equal(await find(['作业',home,'entry']),'');
    await p.goto('https://mooc1.chaoxing.com/mooc2/work/view?workId=1&classId=99');
    assert.equal(await find(scope),'');
    await p.goto(home);
    await set('<button class="zy" onclick="this.remove()">作业</button>');
    assert.equal(await find(scope),'');
    assert.equal(await p.locator('button.zy').count(),1);
  });
  await p.goto(home);
  const detail='/mooc2-ans/mycourse/studentstudy?courseId=42&clazzid=10&chapterId=9';
  await check('verified course iframe',async()=>{
    const frame="https://mooc1.chaoxing.com/mycourse/studentcourse?courseid=42&clazzid=10&cpi=71";
    await set('<iframe src="'+frame.replace('clazzid=10','clazzid=11')+'"></iframe>'+
      '<iframe hidden src="'+frame+'&bad=1"></iframe><iframe src="'+frame+'"></iframe>');
    assert.equal(await find(['catalog',home]),frame);
  });
  await check('chapter actions',async()=>{
    await set('<h3 id="cur11"><a class="clicktitle" href="#"></a></h3>'+
      '<h4 id="cur12" aria-disabled="true"><a class="clicktitle" href="'+detail+'">锁定章节</a></h4>'+
      '<h4 id="cur13"><a class="clicktitle" href="'+detail.replace('clazzid=10','clazzid=11')+'">其他班级</a></h4>'+
      '<h4 id="cur14"><a class="clicktitle" href="https://example.org/">外站</a></h4>'+
      '<h4 id="cur15"><a class="clicktitle" href="'+detail+'">有效章节</a></h4>');
    assert.deepEqual((await ev(tasks)).filter(r=>r.enabled).map(r=>r.title),['有效章节']);
  });
  await check('do not mistake an invisible catalog for the current one',async()=>{
    await set('<iframe hidden></iframe><div id="cur2"><a class="clicktitle" href="'+detail+'">当前目录</a></div>');
    await p.frames()[1].setContent('<h2 id="cur1"><a class="clicktitle" onclick="void(0)">过期目录</a></h2>');
    assert.deepEqual((await ev(tasks)).map(r=>r.title),['当前目录']);
  });
  await check('duplicate chapter titles do not break native playback keys',async()=>{
    await set('<ul><li><a class="posCatalog_name" href="'+detail+'">学习指南</a></li>'+
      '<li><a class="posCatalog_name" href="'+detail+'0">学习指南</a></li></ul>');
    const rows=await ev(tasks);
    assert.equal(rows.length,2);
    assert.notEqual(rows[0].key,rows[1].key);
  });
  await check('chapter uses real data URL over placeholder href',async()=>{
    await set('<h5 id="cur9"><a href="javascript:void(0)" data-href="'+detail+'"><span class="posCatalog_name">章节九</span></a></h5>');
    assert.equal((await ev(tasks))[0].enabled,true);
    assert.equal(await ev('window.smOpenChapter(0)'),true);
    await p.waitForURL('**/studentstudy?**',{timeout:2000});
    assert.equal(new URL(p.url()).searchParams.get('chapterId'),'9');
  });
  assert.deepEqual(results,[]);
}
async function test(type, options) {
  const browser = await type.launch(options);
  try {
    const p = await browser.newPage({viewport:{width:390,height:710}});
    const errors=[];
    p.on('pageerror',e=>errors.push(e.message));
    await p.route('**/*', route=>route.fulfill({status:200,contentType:'text/html',body:'<!doctype html><body></body>'}));
    await p.goto('https://mooc1.chaoxing.com/mycourse/studentcourse?courseid=42&clazzid=10');
    const ev=script=>p.evaluate(script);
    const set=html=>p.setContent('<!doctype html><meta charset=utf-8><body>'+html+'</body>');
    await set('<p>学生姓名？学号及首页信息</p><iframe src="https://mooc2.chaoxing.com/abc"></iframe>');
    assert.equal(await ev(menu),'');
    await set('<iframe></iframe><div hidden class="TiMu">隐藏题目</div>');
    await p.evaluate(html=>{
      const outer=document.querySelector('iframe').contentDocument;
      outer.body.innerHTML='<iframe></iframe>';
      outer.querySelector('iframe').contentDocument.body.innerHTML=html;
    }, exam);
    const text=await ev(menu);
    assert.equal(text,'【第1题】1 + 1 等于几？ A. 二 B. 三\n【第2题】选择偶数 A. 零 B. 一 C. 四');
    assert.equal(await ev(choices(pair)),2);
    const inner=p.frames().at(-1);
    assert.deepEqual(await inner.evaluate(()=>Array.from(document.querySelectorAll('input'),n=>n.checked)),[true,false,true,false,true]);
    assert.equal(await ev(choices(pair)),0);
    await ev(menu);
    assert.equal(await ev(choices('【第1题】B\n【第2题】B')),0);
    await set(exam);
    await ev(menu);
    await ev('document.querySelector(".TiMu p").textContent="另一道题"');
    assert.equal(await ev(choices(pair)),1);
    assert.equal(await p.locator('input:checked').count(),2);
    await set(exam);
    await ev(menu);
    assert.equal(await ev(choices('【第1题】AB\n【第2题】AZ')),0);
    await ev(menu);
    assert.equal(await ev(choices('【第1题】A\n【第1题】B')),0);
    await ev(menu);
    assert.equal(await ev(choices('【第1题】A;alert(0)')),0);
    await ev('window.getSelection().selectAllChildren(document.querySelector(".TiMu p"))');
    assert.equal(await ev(selection),'1 + 1 等于几？');
    assert.equal(await ev(choices(pair)),0);
    await set('<section class="questionBox">'+exam+'</section>');
    await ev('window.getSelection().selectAllChildren(document.querySelector(".TiMu p"))');
    assert.equal(await ev(menu),text);
    assert.equal(await ev(choices(pair)),2);
    await set('<div class="TiMu">'+ '题'.repeat(12001)+'</div>');
    assert.equal(await ev(menu),'__SM_TOO_LONG__');
    await set('<div id="cur1"><a class="clicktitle" onclick="document.body.innerHTML=\'课件正文\'">课件</a></div>');
    assert.match(await ev(status),/仍在目录/);
    assert.equal((await ev(tasks))[0].enabled,true);
    assert.equal(await ev('window.smOpenChapter(0)'),true);
    assert.match(await ev(status),/已显示/);
    await set('<div id="cur1"><a class="clicktitle" target="_blank" href="/mycourse/studentstudy?courseid=88&clazzid=10">错误班级</a></div>');
    await ev(tasks);
    assert.equal(await ev('window.smOpenChapter(0)'),false);
    await set('<div id="cur2"><a class="clicktitle" target="_blank" href="/mycourse/studentstudy?courseid=42&clazzid=10">视频</a></div>');
    await ev(tasks);
    await Promise.all([p.waitForURL('**/studentstudy?**',{timeout:5000}),ev('window.smOpenChapter(0)')]);
    assert.equal(p.context().pages().length,1);
    assert.match(await ev(status),/暂无内容/);
    await set('<iframe src="https://mooc2.chaoxing.com/knowledge/cards"></iframe>');
    assert.match(await ev(status),/内嵌/);
    await set('<video width=320 height=180></video>');
    assert.match(await ev(status),/正在加载播放器/);
    await set('<video width=320 height=180></video><div class="TiMu">互动题</div>');
    await ev('window.count=0;window.v=document.querySelector("video");v.play=()=>{window.count++};Object.defineProperty(v,"currentSrc",{value:"sample"})');
    assert.match(await ev(status),/互动/);
    assert.equal(await ev('count'),0);
    await ev('document.querySelector(".TiMu").remove()');
    await p.evaluate(()=>document.body.insertAdjacentHTML('afterbegin','<video width="320" height="180"></video>'));
    await ev(status);await ev(status);
    assert.equal(await ev('count'),1);
    await ev('Object.defineProperties(v,{paused:{value:false},duration:{value:10},currentTime:{value:6}})');
    assert.match(await ev(status),/60%/);
    await ev('Object.defineProperty(v,"ended",{value:true})');
    assert.equal(await ev(status),'ended');
    await checkRoutes(p,ev,set);
    await p.goto('https://example.org/');
    await set(exam);
    assert.equal(await ev(menu),'');
    assert.equal(await ev(choices(pair)),0);
    assert.deepEqual(await ev(tasks),[]);
    assert.deepEqual(errors,[]);
    console.log(type.name(),browser.version(),'passed navigation, playback, nested questions, answer review and origin tests');
  } finally { await browser.close(); }
}
(async()=>{
  await test(webkit,{});
  await test(chromium,process.platform==='win32'?{channel:'msedge'}:{});
})().catch(e=>{console.error(e);process.exitCode=1;});
