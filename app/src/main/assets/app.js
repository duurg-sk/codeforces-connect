const $=id=>document.getElementById(id);
let problems=[], submissions=[], selected=null, handle=localStorage.getItem('cf_handle')||'';
let activePane='statement';
let currentPage=1, loadingProblems=false, syncingAccount=false, lastAutoRefresh=0;
const PAGE_SIZE=50;
function solutionKey(){return selected?`cf_solution_${key(selected)}_${$('language').value}`:'cf_code_default'}
function saveSolution(){if(!selected)return;localStorage.setItem(solutionKey(),$('code').value);$('saveStatus').textContent='Saved automatically · '+new Date().toLocaleTimeString()}
function setPane(which){activePane=which;$('statementPane').classList.toggle('pane-hidden',which!=='statement');$('editorPane').classList.toggle('pane-hidden',which!=='editor');$('showStatement').classList.toggle('active',which==='statement');$('showEditor').classList.toggle('active',which==='editor')}
let sampleCases=[], sampleRun=null;
function normalizedOutput(value){return String(value??'').replace(/\\r\\n/g,'\\n').trim();}
window.onStatementLoaded=function(markup,error){
 $('statementContent').innerHTML=error?'<div class="empty">'+esc(error)+'</div>':markup;
 sampleCases=[...$('statementContent').querySelectorAll('.sample-test')].map((node)=>({
  input:node.querySelector('.input pre')?.textContent??'',
  output:node.querySelector('.output pre')?.textContent??''
 })).filter(x=>x.input!==''||x.output!=='');
 const btn=$('runSamples');btn.disabled=!sampleCases.length;
 btn.textContent=sampleCases.length?'▶ Run samples ('+sampleCases.length+')':'▶ Run samples (unavailable)';
};
window.onSourceLoaded=function(title,code,error){$('sourceTitle').textContent=title||'Submission code';$('sourceCode').textContent=error||code||'Source code unavailable.';$('sourceModal').classList.remove('hidden');};
window.onSubmissionResult=function(message,success,submissionId){const text=message+(submissionId?' · Submission #'+submissionId:'');const box=$('submissionFeedback');box.classList.remove('hidden');box.classList.toggle('success',!!success);box.textContent=text;$('submissionStatus').textContent=text;if(success){$('syncInfo').textContent='Submission sent. Updating your submissions automatically…';setTimeout(()=>syncAccount(),3500);}};
window.onCodeRunResult=function(result){
 if(sampleRun){
  const item=sampleRun.cases[sampleRun.index];
  const actual=result||'';
  const passed=!/OnlineCompiler (rejected|error)|Could not run code|Add your OnlineCompiler/i.test(actual)&&normalizedOutput(actual)===normalizedOutput(item.output);
  sampleRun.results.push({number:sampleRun.index+1,passed,expected:item.output,actual});
  sampleRun.index++;
  runNextSample();
  return;
 }
 $('output').textContent=result||'(No output)';$('run').disabled=false;$('run').textContent='▶ Run custom input';
};
function updateCompilerKeyStatus(){const ok=!!(window.Android&&Android.hasCompilerApiKey());$('compilerKeyStatus').textContent=ok?'API key saved securely on this device.':'No API key saved on this device.';$('compilerKeyStatus').classList.toggle('success-text',ok);}
const solved=new Set(), attempted=new Set();
let lastApiCall=0;
async function jsonp(url){const wait=Math.max(0,2100-(Date.now()-lastApiCall));if(wait)await sleep(wait);lastApiCall=Date.now();return new Promise((resolve,reject)=>{const cb='cfcb_'+Math.random().toString(36).slice(2);const s=document.createElement('script');const timer=setTimeout(()=>{cleanup();reject(new Error('Codeforces API timed out. Try again later.'));},25000);function cleanup(){clearTimeout(timer);delete window[cb];s.remove()}window[cb]=data=>{cleanup();if(data.status!=='OK')reject(new Error(data.comment||'Codeforces API error'));else resolve(data.result)};s.onerror=()=>{cleanup();reject(new Error('Could not reach Codeforces API. Check your connection.'))};s.src=url+(url.includes('?')?'&':'?')+'jsonp='+cb;document.body.appendChild(s)})}
const sleep=ms=>new Promise(r=>setTimeout(r,ms));
function showTab(name){document.querySelectorAll('.page').forEach(x=>x.classList.toggle('active',x.id===name));document.querySelectorAll('.tab').forEach(x=>x.classList.toggle('active',x.dataset.tab===name));}
document.querySelectorAll('.tab').forEach(b=>b.onclick=()=>showTab(b.dataset.tab));
function fillFilters(){const ratings=[...new Set(problems.map(p=>p.rating).filter(Boolean))].sort((a,b)=>a-b);$('rating').innerHTML='<option value="">All ratings</option>'+ratings.map(x=>`<option>${x}</option>`).join('');const tags=[...new Set(problems.flatMap(p=>p.tags||[]))].sort();$('tag').innerHTML='<option value="">All tags</option>'+tags.map(x=>`<option>${esc(x)}</option>`).join('')}
function esc(s){return String(s??'').replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]))}
function key(p){return `${p.contestId}${p.index}`}
function compareCodeforcesOrder(a,b){
 const contestDiff=(b.contestId||0)-(a.contestId||0);if(contestDiff)return contestDiff;
 const split=s=>{const m=String(s||'').match(/^([A-Za-z]+)(\d*)$/);return m?[m[1].toUpperCase(),Number(m[2]||0)]:[String(s||''),0]};
 const [ap,an]=split(a.index),[bp,bn]=split(b.index);return ap.localeCompare(bp)||an-bn;
}
function renderPagination(total,pageCount){
 const el=$('pagination');if(!total){el.innerHTML='';return}
 const first=Math.max(1,Math.min(pageCount-8,currentPage-4)),last=Math.min(pageCount,first+8);let buttons='';
 buttons+=`<button class="page-btn" data-page="1" ${currentPage===1?'disabled':''}>«</button><button class="page-btn" data-page="${currentPage-1}" ${currentPage===1?'disabled':''}>‹</button>`;
 if(first>1)buttons+='<span class="page-ellipsis">…</span>';
 for(let p=first;p<=last;p++)buttons+=`<button class="page-btn ${p===currentPage?'current':''}" data-page="${p}">${p}</button>`;
 if(last<pageCount)buttons+='<span class="page-ellipsis">…</span>';
 buttons+=`<button class="page-btn" data-page="${currentPage+1}" ${currentPage===pageCount?'disabled':''}>›</button><button class="page-btn" data-page="${pageCount}" ${currentPage===pageCount?'disabled':''}>»</button>`;
 el.innerHTML=`<div class="page-info">Page ${currentPage} of ${pageCount} · ${total.toLocaleString()} problems</div><div class="page-controls">${buttons}</div>`;
 el.querySelectorAll('[data-page]').forEach(b=>b.onclick=()=>{const p=Number(b.dataset.page);if(p>=1&&p<=pageCount&&p!==currentPage){currentPage=p;renderProblems();$('problemList').scrollIntoView({behavior:'smooth',block:'start'})}});
}
function renderProblems(){
 const q=$('search').value.toLowerCase().trim(),r=$('rating').value,t=$('tag').value,st=$('status').value,sort=$('sort').value;
 let list=problems.filter(p=>(!q||p.name.toLowerCase().includes(q)||key(p).toLowerCase().includes(q))&&(!r||String(p.rating)===r)&&(!t||(p.tags||[]).includes(t))&&(!st||(st==='solved'?solved.has(key(p)):st==='attempted'?attempted.has(key(p))&&!solved.has(key(p)):!solved.has(key(p))&&!attempted.has(key(p)))));
 if(sort==='rating-down')list.sort((a,b)=>(b.rating??-1)-(a.rating??-1)||((a.solvedCount||0)-(b.solvedCount||0))||compareCodeforcesOrder(a,b));
 else if(sort==='name')list.sort((a,b)=>a.name.localeCompare(b.name));
 else if(sort==='solves')list.sort((a,b)=>(b.solvedCount||0)-(a.solvedCount||0)||compareCodeforcesOrder(a,b));
 else if(sort==='rating-up')list.sort((a,b)=>(a.rating??Infinity)-(b.rating??Infinity)||((b.solvedCount||0)-(a.solvedCount||0))||compareCodeforcesOrder(a,b));
 else list.sort(compareCodeforcesOrder);
 $('totalCount').textContent=problems.length.toLocaleString();const pageCount=Math.max(1,Math.ceil(list.length/PAGE_SIZE));currentPage=Math.min(currentPage,pageCount);
 const pageItems=list.slice((currentPage-1)*PAGE_SIZE,currentPage*PAGE_SIZE);
 $('problemList').innerHTML=pageItems.map(p=>{const k=key(p),state=solved.has(k)?'<span class="solved">✓ Solved</span>':attempted.has(k)?'<span class="attempted">● Tried</span>':'<span>○ Unsolved</span>';return `<article class="problem"><div class="problem-main"><div class="problem-title">${esc(p.name)}</div><div class="problem-meta">${esc(k)} · ${(p.tags||[]).slice(0,3).map(esc).join(' · ')} · ${state}</div></div><span class="ratingpill">${p.rating??' unrated '}</span><button class="outline" data-open="${esc(k)}">Solve</button></article>`}).join('')||'<div class="empty">No problems match these filters.</div>';
 document.querySelectorAll('[data-open]').forEach(b=>b.onclick=()=>chooseProblem(b.dataset.open));renderPagination(list.length,pageCount);
}
async function loadProblemset(){if(loadingProblems)return;loadingProblems=true;try{const result=await jsonp('https://codeforces.com/api/problemset.problems');problems=result.problems.map((p,i)=>({...p,solvedCount:result.problemStatistics[i]?.solvedCount||0,cfOrder:i}));localStorage.setItem('cf_problem_cache',JSON.stringify(problems));fillFilters();renderProblems();$('syncInfo').textContent='Problemset updated automatically · '+problems.length.toLocaleString()+' problems';lastAutoRefresh=Date.now();}catch(e){const cache=localStorage.getItem('cf_problem_cache');if(cache&&!problems.length){try{problems=JSON.parse(cache);fillFilters();renderProblems();$('syncInfo').textContent='Offline mode · showing your saved problemset. '+e.message}catch{}}else $('syncInfo').textContent='Problemset update failed: '+e.message;}finally{loadingProblems=false}}
async function syncAccount(){if(!handle||syncingAccount)return;syncingAccount=true;try{const info=await jsonp('https://codeforces.com/api/user.info?handles='+encodeURIComponent(handle));handle=info[0].handle;localStorage.setItem('cf_handle',handle);const data=await jsonp('https://codeforces.com/api/user.status?handle='+encodeURIComponent(handle)+'&from=1&count=1000');submissions=data;solved.clear();attempted.clear();for(const s of data){if(!s.problem)continue;const k=key(s.problem);attempted.add(k);if(s.verdict==='OK')solved.add(k)}$('syncInfo').textContent=`Synced @${handle}: ${solved.size} solved from the latest ${data.length} submissions.`;renderProblems();renderSubmissions();renderProgress();$('syncInfo').textContent=`Automatically synced @${handle} · ${solved.size} solved`;}catch(e){$('syncInfo').textContent='Account sync: '+e.message}finally{syncingAccount=false}}
function chooseProblem(k){if(selected)saveSolution();selected=problems.find(p=>key(p)===k);if(!selected)return;localStorage.setItem('cf_selected',k);$('selectedProblem').textContent=`${selected.name} · ${key(selected)} · ${selected.rating??'Unrated'}`;$('code').value=localStorage.getItem(solutionKey())??starter($('language').value);saveSolution();showTab('editor');setPane('statement');$('statementContent').innerHTML='<div class="empty">Loading full problem statement…</div>';if(window.Android&&Android.loadProblemStatement)Android.loadProblemStatement(selected.contestId,selected.index);else $('statementContent').innerHTML=`<p>Open the official statement: <a href="https://codeforces.com/contest/${selected.contestId}/problem/${selected.index}">Codeforces problem ${key(selected)}</a></p>`;}
function openProblemUrl(){if(!selected)return;const url=`https://codeforces.com/contest/${selected.contestId}/problem/${selected.index}`;if(window.Android)Android.openProblem(url);else window.open(url,'_blank')}
function starter(lang){if(lang.startsWith('Python'))return '';if(lang.startsWith('GNU C++'))return '#include <bits/stdc++.h>\\nusing namespace std;\\n\\nint main() {\\n    ios::sync_with_stdio(false);\\n    cin.tie(nullptr);\\n    \\n    return 0;\\n}\\n';if(lang.startsWith('Java'))return 'import java.util.*;\\n\\npublic class Main {\\n    public static void main(String[] args) {\\n        Scanner sc = new Scanner(System.in);\\n        \\n    }\\n}\\n';return ''}
const runtimes={'Python 3':['python','*'],'GNU C++17':['cpp','*'],'GNU C++20 (64)':['cpp','*'],'Java 21':['java','*'],'JavaScript (Node.js)':['javascript','*'],'C# 12':['csharp','*'],'Go':['go','*'],'Rust 2021':['rust','*']};
function runNextSample(){
 if(!sampleRun)return;
 if(sampleRun.index>=sampleRun.cases.length){
  const results=sampleRun.results;
  const passed=results.filter(x=>x.passed).length;
  $('output').textContent='Sample tests: '+passed+'/'+results.length+' passed\\n\\n'+results.map(x=>(x.passed?'✓':'✗')+' Sample '+x.number+' — '+(x.passed?'Passed':'Failed')+'\\nExpected:\\n'+x.expected+'\\nYour output:\\n'+x.actual).join('\\n\\n');
  sampleRun=null;$('runSamples').disabled=false;$('runSamples').textContent='▶ Run samples ('+sampleCases.length+')';
  return;
 }
 const item=sampleRun.cases[sampleRun.index];
 const lang=$('language').value,[language,version]=runtimes[lang]||[];
 $('output').textContent='Running sample '+(sampleRun.index+1)+' of '+sampleRun.cases.length+'…';
 Android.runCode(language,version,$('code').value,item.input);
}
function runSamples(){
 if(!sampleCases.length){$('output').textContent='No public sample tests were found in this problem statement.';return}
 if(!$('code').value.trim()){$('output').textContent='Write your solution first.';return}
 if(!window.Android||!Android.runCode){$('output').textContent='Sample execution is available in the Android app.';return}
 if(!Android.hasCompilerApiKey()){$('output').textContent='Add your OnlineCompiler API key first: tap API Settings.';return}
 sampleRun={cases:sampleCases,index:0,results:[]};$('runSamples').disabled=true;runNextSample();
}
async function runCode(){const lang=$('language').value,[language,version]=runtimes[lang]||[];if(!language)return;if(!$('code').value.trim()){$('output').textContent='Write your code first.';return}if(!window.Android||!Android.runCode){$('output').textContent='Code execution is available in the Android app.';return}if(!Android.hasCompilerApiKey()){$('output').textContent='Add your OnlineCompiler API key first: tap API Settings in the top bar.';return}$('run').disabled=true;$('run').textContent='Running…';$('output').textContent='Executing on OnlineCompiler…';Android.runCode(language,version,$('code').value,$('input').value);}
function submitCode(){if(!selected){alert('Choose a problem first.');return}const code=$('code').value;if(!code.trim()){alert('Write your solution first.');return}if(!window.Android||!Android.prepareSubmission){alert('In-app submission is available in the Android app.');return}const box=$('submissionFeedback');box.classList.remove('hidden','success');box.textContent='Sending your solution securely through your signed-in Codeforces session…';$('submissionStatus').textContent=box.textContent;Android.prepareSubmission(selected.contestId,selected.index,code,$('language').value);}
function renderSubmissions(){if(!submissions.length){$('submissionList').innerHTML='<div class="empty">No submissions loaded.</div>';return}$('submissionList').innerHTML=submissions.slice(0,100).map(s=>`<article class="problem"><div class="problem-main"><div class="problem-title">${esc(s.problem?.name||'Unknown problem')}</div><div class="problem-meta">${esc(s.problem?key(s.problem):'')} · ${esc(s.programmingLanguage||'')} · ${s.passedTestCount||0} tests · #${s.id}</div></div><span class="ratingpill" style="color:${s.verdict==='OK'?'#44d49a':s.verdict==='WRONG_ANSWER'?'#ff7777':'#f5bd62'}">${esc(s.verdict||'PENDING')}</span><button class="outline" data-view-code="${s.id}" data-contest="${s.contestId}">View code</button></article>`).join('');document.querySelectorAll('[data-view-code]').forEach(b=>b.onclick=()=>{const s=submissions.find(x=>String(x.id)===b.dataset.viewCode);$('sourceTitle').textContent=(s?.problem?.name||'Submission')+' · #'+b.dataset.viewCode;$('sourceCode').textContent='Loading source code…';$('sourceModal').classList.remove('hidden');if(window.Android)Android.loadSubmissionSource(Number(b.dataset.contest),Number(b.dataset.viewCode));else $('sourceCode').textContent='Open the Android app to load source code inside the app.'})}
function renderCalendar(){const el=$('practiceCalendar');if(!el)return;const days={};for(const s of submissions){if(s.verdict==='OK'&&s.creationTimeSeconds){const d=new Date(s.creationTimeSeconds*1000).toISOString().slice(0,10);days[d]=(days[d]||0)+1}}const today=new Date();const start=new Date(today);start.setDate(today.getDate()-363);start.setDate(start.getDate()-start.getDay());let html='';for(let w=0;w<53;w++){html+='<div class="cal-week">';for(let d=0;d<7;d++){const date=new Date(start);date.setDate(start.getDate()+w*7+d);const iso=date.toISOString().slice(0,10),n=days[iso]||0;html+=`<span class="cal-day level-${n===0?0:n===1?1:n<=3?2:n<=6?3:4}" title="${iso}: ${n} accepted submissions"></span>`}html+='</div>'}el.innerHTML=html;const active=Object.keys(days).sort();let streak=0;const cursor=new Date();cursor.setHours(0,0,0,0);let keyDate=cursor.toISOString().slice(0,10);if(!days[keyDate])cursor.setDate(cursor.getDate()-1);while(days[cursor.toISOString().slice(0,10)]){streak++;cursor.setDate(cursor.getDate()-1)}$('streakLabel').textContent=`${streak} day current streak · ${active.length} active days in history`}
function renderProgress(){renderCalendar();const total=submissions.length,ok=submissions.filter(s=>s.verdict==='OK').length;$('solvedMetric').textContent=solved.size;$('attemptedMetric').textContent=attempted.size;$('accuracyMetric').textContent=total?Math.round(ok/total*100)+'%':'0%';const counts={};for(const p of problems){if(solved.has(key(p))&&p.rating)counts[p.rating]=(counts[p.rating]||0)+1}const max=Math.max(1,...Object.values(counts));$('ratingChart').innerHTML=Object.keys(counts).sort((a,b)=>a-b).map(r=>`<div class="barrow"><b>${r}</b><div class="barbg"><div class="barfill" style="width:${counts[r]/max*100}%"></div></div><span>${counts[r]}</span></div>`).join('')||'<p class="muted">No solved rated problems found yet.</p>'}
$('closeSource').onclick=()=>$('sourceModal').classList.add('hidden');$('run').onclick=runCode;$('runSamples').onclick=runSamples;
$('compilerSettingsBtn').onclick=()=>{$('compilerApiKey').value='';updateCompilerKeyStatus();$('compilerModal').classList.remove('hidden')};$('closeCompilerModal').onclick=()=>$('compilerModal').classList.add('hidden');$('saveCompilerKey').onclick=()=>{const key=$('compilerApiKey').value.trim();if(!key){$('compilerKeyStatus').textContent='Paste your API key first.';return}const ok=!!(window.Android&&Android.saveCompilerApiKey(key));$('compilerApiKey').value='';$('compilerKeyStatus').textContent=ok?'API key saved securely on this device.':'Could not save the key. Please try again.';if(ok)setTimeout(()=>$('compilerModal').classList.add('hidden'),900)};$('removeCompilerKey').onclick=()=>{if(window.Android)Android.removeCompilerApiKey();$('compilerApiKey').value='';updateCompilerKeyStatus()};$('submit').onclick=submitCode;['search','rating','tag','status','sort'].forEach(id=>$(id).addEventListener(id==='search'?'input':'change',()=>{currentPage=1;renderProblems()}));$('language').onchange=()=>{localStorage.setItem('cf_language',$('language').value);$('code').value=selected?(localStorage.getItem(solutionKey())??starter($('language').value)):starter($('language').value);saveSolution()};$('code').addEventListener('input',saveSolution);$('showStatement').onclick=()=>setPane('statement');$('showEditor').onclick=()=>setPane('editor');$('backToProblems').onclick=()=>showTab('problems');
$('accountBtn').onclick=()=>{$('handle').value=handle;$('accountModal').classList.remove('hidden')};$('closeModal').onclick=()=>$('accountModal').classList.add('hidden');$('saveHandle').onclick=async()=>{handle=$('handle').value.trim();if(!handle)return;localStorage.setItem('cf_handle',handle);$('accountModal').classList.add('hidden');await syncAccount()};$('webLogin').onclick=()=>{if(window.Android)Android.openLogin();else window.open('https://codeforces.com/enter','_blank')};
if(handle){$('accountBtn').textContent='@'+handle}else if(window.Android && Android.isLoggedIn()){$('accountBtn').textContent='Codeforces connected'}else $('accountBtn').textContent='Connect account';
updateCompilerKeyStatus();
const savedLang=localStorage.getItem('cf_language');if(savedLang&&[...$('language').options].some(o=>o.value===savedLang))$('language').value=savedLang;$('code').value=starter($('language').value);const cache=localStorage.getItem('cf_problem_cache');if(cache){try{problems=JSON.parse(cache);fillFilters();renderProblems();$('syncInfo').textContent='Loaded saved problemset. Refresh to update.';const k=localStorage.getItem('cf_selected');if(k&&problems.some(p=>key(p)===k)){selected=problems.find(p=>key(p)===k);$('selectedProblem').textContent=`${selected.name} · ${key(selected)} · ${selected.rating??'Unrated'}`;$('code').value=localStorage.getItem(solutionKey())??starter($('language').value);if(window.Android&&Android.loadProblemStatement)Android.loadProblemStatement(selected.contestId,selected.index)}}catch{}}

// Automatic first load, background refresh, and refresh-on-return.
setTimeout(()=>{loadProblemset();if(handle)setTimeout(syncAccount,2300)},350);
setInterval(()=>{if(document.visibilityState==='visible'){loadProblemset();if(handle)setTimeout(syncAccount,2300)}},5*60*1000);
document.addEventListener('visibilitychange',()=>{if(document.visibilityState==='visible'&&Date.now()-lastAutoRefresh>90*1000){loadProblemset();if(handle)setTimeout(syncAccount,2300)}});
